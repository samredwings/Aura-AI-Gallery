package ai.sakana.aura.gallery.data.vision.ncnn

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Application-scoped boundary for NCNN model storage and device eligibility.
 * Runtime probing occurs only for an explicit model-install request.
 */
@Singleton
internal class NcnnModelManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val runtimeManager: NcnnRuntimeManager,
) {
    private val installer = NcnnModelInstaller(File(context.filesDir, MODEL_DIRECTORY))

    suspend fun readDeviceProfile(): NcnnDeviceProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        val runtimeState = runtimeManager.initialize()
        val ready = runtimeState as? NcnnRuntimeState.Ready
        val appHeapMb = (Runtime.getRuntime().maxMemory() / BYTES_PER_MB)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()

        return NcnnDeviceProfile(
            totalRamMb = if (activityManager == null) 0L else memoryInfo.totalMem / BYTES_PER_MB,
            appHeapMb = appHeapMb,
            supportedAbis = Build.SUPPORTED_ABIS.toSet(),
            runtimeLoaded = ready != null,
            vulkanBackendReady = (ready?.vulkanDeviceCount ?: 0) > 0,
        )
    }

    fun inspectInstalled(spec: NcnnModelSpec): NcnnModelInstalledState =
        installer.inspectInstalled(spec)

    fun install(
        spec: NcnnModelSpec,
        device: NcnnDeviceProfile,
        downloadedArtifacts: Map<NcnnModelArtifactRole, File>,
    ): NcnnModelInstallResult = installer.install(spec, device, downloadedArtifacts)

    fun installedDirectory(spec: NcnnModelSpec): File =
        File(File(context.filesDir, MODEL_DIRECTORY).let { File(it, spec.id) }, spec.version)

    private companion object {
        const val MODEL_DIRECTORY = "ncnn-models"
        const val BYTES_PER_MB = 1024L * 1024L
    }
}
