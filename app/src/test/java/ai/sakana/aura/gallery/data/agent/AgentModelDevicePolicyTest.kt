package ai.sakana.aura.gallery.data.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentModelDevicePolicyTest {

    @Test
    fun qwen35RequiresFourGbRamAndA256MbAppHeap() {
        val allowed = AgentDeviceProfile(4_096, 256, setOf("arm64-v8a"))
        assertTrue(AgentModelDevicePolicy.evaluate(AgentModelCatalog.LOCAL_LLM, allowed).isSupported)

        val ramFailure = AgentModelDevicePolicy.evaluate(AgentModelCatalog.LOCAL_LLM, allowed.copy(totalRamMb = 4_095))
        assertFalse(ramFailure.isSupported)
        assertTrue(ramFailure.reason.orEmpty().contains("RAM"))
        assertFalse(
            AgentModelDevicePolicy.evaluate(
                AgentModelCatalog.LOCAL_LLM,
                allowed.copy(appHeapMb = 255),
            ).isSupported,
        )
    }

    @Test
    fun lamaUsesItsLowerRamAndHeapFloor() {
        val profile = AgentDeviceProfile(3_072, 192, setOf("arm64-v8a"))
        assertTrue(AgentModelDevicePolicy.evaluate(AgentModelCatalog.INPAINTING, profile).isSupported)
        assertFalse(
            AgentModelDevicePolicy.evaluate(AgentModelCatalog.INPAINTING, profile.copy(totalRamMb = 3_071)).isSupported,
        )
        assertFalse(
            AgentModelDevicePolicy.evaluate(AgentModelCatalog.INPAINTING, profile.copy(appHeapMb = 191)).isSupported,
        )
    }

    @Test
    fun modelsReject32BitOnlyDevices() {
        val profile = AgentDeviceProfile(8_192, 512, setOf("armeabi-v7a"))
        val result = AgentModelDevicePolicy.evaluate(AgentModelCatalog.LOCAL_LLM, profile)
        assertFalse(result.isSupported)
        assertTrue(result.reason.orEmpty().contains("64-bit"))
    }

    @Test
    fun missingRamInformationFailsClosed() {
        val result = AgentModelDevicePolicy.evaluate(
            AgentModelCatalog.INPAINTING,
            AgentDeviceProfile(0, 512, setOf("arm64-v8a")),
        )
        assertFalse(result.isSupported)
        assertTrue(result.reason.orEmpty().contains("could not be determined"))
    }

    @Test
    fun compatibleDeviceHasNoWarning() {
        val result = AgentModelDevicePolicy.evaluate(
            AgentModelCatalog.INPAINTING,
            AgentDeviceProfile(6_144, 384, setOf("arm64-v8a", "armeabi-v7a")),
        )
        assertTrue(result.isSupported)
        assertNull(result.reason)
    }

    @Test
    fun eachModelHasAnExplicitEligibilityFloor() {
        assertEquals(4_096, AgentModelCatalog.LOCAL_LLM.minimumRamMb)
        assertEquals(256, AgentModelCatalog.LOCAL_LLM.minimumAppHeapMb)
        assertEquals(1_536, AgentModelCatalog.LOCAL_LLM.minimumAvailableRamMb)
        assertEquals(3_072, AgentModelCatalog.INPAINTING.minimumRamMb)
        assertEquals(192, AgentModelCatalog.INPAINTING.minimumAppHeapMb)
        assertNotNull(AgentModelCatalog.LOCAL_LLM.supportedAbis)
    }
}
