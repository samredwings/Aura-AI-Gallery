package ai.sakana.aura.gallery.data.vision.ncnn

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Process-local lifecycle states for the bundled NCNN runtime.
 *
 * "Ready" means the pinned JNI runtime and CPU backend were probed successfully. It does not
 * mean a model is installed, a model session exists, or that an image operation is available.
 */
internal sealed interface NcnnRuntimeState {
    data object NotLoaded : NcnnRuntimeState
    data object Loading : NcnnRuntimeState
    data object NotInstalled : NcnnRuntimeState

    data class Ready(
        val release: String,
        val cpuCount: Int,
        val vulkanDeviceCount: Int,
    ) : NcnnRuntimeState

    data class Unavailable(
        val reason: NcnnRuntimeUnavailableReason,
    ) : NcnnRuntimeState

    data object Failed : NcnnRuntimeState
}

internal class NcnnRuntimeNotReadyException(
    val state: NcnnRuntimeState,
) : IllegalStateException("NCNN runtime is not ready: $state")

/**
 * Coordinates a single lazy native-runtime probe and serializes access to the future native
 * session boundary. It deliberately exposes no model inference API until model/session support
 * and licensing are approved.
 */
internal class NcnnRuntimeLifecycleController(
    private val probe: () -> NcnnRuntimeProbe,
    maxConcurrentInferences: Int = 1,
) {
    init {
        require(maxConcurrentInferences > 0) {
            "NCNN inference concurrency must be positive."
        }
    }

    private val initializationMutex = Mutex()
    private val inferencePermits = Semaphore(maxConcurrentInferences)
    private val mutableState = MutableStateFlow<NcnnRuntimeState>(NcnnRuntimeState.NotLoaded)

    val state: StateFlow<NcnnRuntimeState> = mutableState.asStateFlow()

    suspend fun initialize(): NcnnRuntimeState = initializationMutex.withLock {
        when (val current = mutableState.value) {
            is NcnnRuntimeState.Ready,
            is NcnnRuntimeState.NotInstalled,
            is NcnnRuntimeState.Unavailable,
            is NcnnRuntimeState.Failed,
            -> return@withLock current
            NcnnRuntimeState.NotLoaded,
            NcnnRuntimeState.Loading,
            -> Unit
        }

        mutableState.value = NcnnRuntimeState.Loading
        val result = try {
            withContext(Dispatchers.IO) { probe() }
        } catch (cancelled: CancellationException) {
            mutableState.value = NcnnRuntimeState.NotLoaded
            throw cancelled
        } catch (_: Exception) {
            NcnnRuntimeState.Failed
        }

        mutableState.value = when (result) {
            is NcnnRuntimeProbe.Ready -> NcnnRuntimeState.Ready(
                release = result.release,
                cpuCount = result.cpuCount,
                vulkanDeviceCount = result.vulkanDeviceCount,
            )
            is NcnnRuntimeProbe.Unavailable -> when (result.reason) {
                NcnnRuntimeUnavailableReason.NATIVE_LIBRARY_MISSING ->
                    NcnnRuntimeState.NotInstalled
                else -> NcnnRuntimeState.Unavailable(result.reason)
            }
        }
        mutableState.value
    }

    /**
     * Reserves a bounded slot for future native inference/session work.
     * The caller must still create/use/release a real NCNN model session separately.
     */
    suspend fun <T> withInferencePermit(
        block: suspend (NcnnRuntimeState.Ready) -> T,
    ): T {
        val runtime = initialize() as? NcnnRuntimeState.Ready
            ?: throw NcnnRuntimeNotReadyException(state.value)

        return inferencePermits.withPermit {
            // Re-check after waiting: a future lifecycle reset must not hand a stale ready state
            // to work that was queued before the reset.
            val latest = state.value as? NcnnRuntimeState.Ready
                ?: throw NcnnRuntimeNotReadyException(state.value)
            block(if (latest == runtime) latest else latest)
        }
    }
}

/** Hilt-owned process singleton. Native code remains lazy until initialize() is explicitly called. */
@javax.inject.Singleton
internal class NcnnRuntimeManager @javax.inject.Inject constructor() {
    private val lifecycle = NcnnRuntimeLifecycleController(
        probe = { NcnnRuntimeLoader.probe() },
        maxConcurrentInferences = DEFAULT_MAX_CONCURRENT_INFERENCES,
    )

    val state: StateFlow<NcnnRuntimeState>
        get() = lifecycle.state

    suspend fun initialize(): NcnnRuntimeState = lifecycle.initialize()

    suspend fun <T> withInferencePermit(
        block: suspend (NcnnRuntimeState.Ready) -> T,
    ): T = lifecycle.withInferencePermit(block)

    private companion object {
        const val DEFAULT_MAX_CONCURRENT_INFERENCES = 1
    }
}
