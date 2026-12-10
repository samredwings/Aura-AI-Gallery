package ai.sakana.aura.gallery.data.vision.ncnn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NcnnRuntimeManagerTest {
    private fun runtimeController(probe: () -> NcnnRuntimeProbe) =
        NcnnRuntimeLifecycleController(probe = probe)

    private fun readyProbe() = NcnnRuntimeProbe.Ready(
        release = NcnnRuntimeLoader.EXPECTED_RELEASE,
        cpuCount = 8,
        vulkanDeviceCount = 1,
    )

    @Test
    fun runtimeStartsNotLoadedAndProbeIsExplicit() = runBlocking {
        var calls = 0
        val manager = runtimeController {
            calls += 1
            readyProbe()
        }

        assertEquals(NcnnRuntimeState.NotLoaded, manager.state.value)
        assertEquals(0, calls)
        assertTrue(manager.initialize() is NcnnRuntimeState.Ready)
        assertTrue(manager.initialize() is NcnnRuntimeState.Ready)
        assertEquals(1, calls)
    }

    @Test
    fun missingNativeLibraryMapsToNotInstalled() = runBlocking {
        val manager = runtimeController {
            NcnnRuntimeProbe.Unavailable(NcnnRuntimeUnavailableReason.NATIVE_LIBRARY_MISSING)
        }

        assertEquals(NcnnRuntimeState.NotInstalled, manager.initialize())
        assertEquals(NcnnRuntimeState.NotInstalled, manager.state.value)
    }

    @Test
    fun unsupportedRuntimeRemainsUnavailable() = runBlocking {
        val manager = runtimeController {
            NcnnRuntimeProbe.Unavailable(NcnnRuntimeUnavailableReason.RELEASE_MISMATCH)
        }

        val state = manager.initialize()
        assertEquals(
            NcnnRuntimeState.Unavailable(NcnnRuntimeUnavailableReason.RELEASE_MISMATCH),
            state,
        )
    }

    @Test
    fun unexpectedProbeFailureBecomesFailedWithoutCrashingCaller() = runBlocking {
        val manager = runtimeController {
            throw IllegalStateException("native probe failed")
        }

        assertEquals(NcnnRuntimeState.Failed, manager.initialize())
        assertEquals(NcnnRuntimeState.Failed, manager.state.value)
    }

    @Test
    fun concurrentInitializersShareOneNativeProbe() = runBlocking {
        val calls = AtomicInteger()
        val probeEntered = CountDownLatch(1)
        val releaseProbe = CountDownLatch(1)
        val manager = runtimeController {
            calls.incrementAndGet()
            probeEntered.countDown()
            check(releaseProbe.await(5, TimeUnit.SECONDS)) {
                "Timed out waiting to release fake native probe."
            }
            readyProbe()
        }

        val first = async(Dispatchers.Default) { manager.initialize() }
        assertTrue(probeEntered.await(5, TimeUnit.SECONDS))
        val remaining = (1..5).map {
            async(Dispatchers.Default) { manager.initialize() }
        }
        releaseProbe.countDown()

        val states = (listOf(first) + remaining).awaitAll()
        assertEquals(1, calls.get())
        assertTrue(states.all { it is NcnnRuntimeState.Ready })
    }

    @Test
    fun inferencePermitSerializesNativeWorkByDefault() = runBlocking {
        val manager = NcnnRuntimeLifecycleController(::readyProbe)
        val active = AtomicInteger()
        val peak = AtomicInteger()

        (1..5).map {
            async(Dispatchers.Default) {
                manager.withInferencePermit {
                    val current = active.incrementAndGet()
                    peak.updateAndGet { previous -> maxOf(previous, current) }
                    delay(20)
                    active.decrementAndGet()
                }
            }
        }.awaitAll()

        assertEquals(1, peak.get())
        assertEquals(0, active.get())
    }

    @Test
    fun inferencePermitRejectsUnavailableRuntime() = runBlocking {
        var invoked = false
        val manager = runtimeController {
            NcnnRuntimeProbe.Unavailable(NcnnRuntimeUnavailableReason.CPU_BACKEND_UNAVAILABLE)
        }

        val result = runCatching {
            manager.withInferencePermit {
                invoked = true
            }
        }

        assertTrue(result.isFailure)
        assertFalse(invoked)
        assertTrue(result.exceptionOrNull() is NcnnRuntimeNotReadyException)
    }

    @Test
    fun invalidInferenceConcurrencyIsRejected() {
        val result = runCatching {
            NcnnRuntimeLifecycleController(::readyProbe, maxConcurrentInferences = 0)
        }

        assertTrue(result.isFailure)
    }
}
