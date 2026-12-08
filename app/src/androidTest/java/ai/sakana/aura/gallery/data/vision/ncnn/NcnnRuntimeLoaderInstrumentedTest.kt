package ai.sakana.aura.gallery.data.vision.ncnn

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NcnnRuntimeLoaderInstrumentedTest {
    @Test
    fun pinnedNativeRuntimeLoadsAndReportsCpuBackend() {
        val result = NcnnRuntimeLoader.probe()

        assertTrue("NCNN native runtime unavailable: $result", result is NcnnRuntimeProbe.Ready)
        result as NcnnRuntimeProbe.Ready
        assertEquals(NcnnRuntimeLoader.EXPECTED_RELEASE, result.release)
        assertTrue("NCNN did not report a CPU core", result.cpuCount > 0)
        assertTrue("Vulkan device count must never be negative", result.vulkanDeviceCount >= 0)
    }
}
