package ai.sakana.aura.gallery.data.vision.ncnn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NcnnExecutionPolicyTest {
    private val requirements = NcnnModelRequirements(
        modelId = "test-portrait-segmentation",
        minimumRamMb = 4_096,
        minimumAppHeapMb = 256,
        supportedAbis = setOf("arm64-v8a", "x86_64"),
    )

    private fun device(
        totalRamMb: Long = 8_192,
        appHeapMb: Int = 384,
        supportedAbis: Set<String> = setOf("arm64-v8a"),
        runtimeLoaded: Boolean = true,
        vulkanBackendReady: Boolean = true,
    ) = NcnnDeviceProfile(
        totalRamMb = totalRamMb,
        appHeapMb = appHeapMb,
        supportedAbis = supportedAbis,
        runtimeLoaded = runtimeLoaded,
        vulkanBackendReady = vulkanBackendReady,
    )

    @Test
    fun selectsVulkanOnlyAfterNativeProbeAndKeepsCpuFallback() {
        val plan = NcnnExecutionPolicy.plan(requirements, device(vulkanBackendReady = true))

        assertTrue(plan.isSupported)
        assertEquals(NcnnBackend.VULKAN, plan.primaryBackend)
        assertEquals(NcnnBackend.CPU, plan.fallbackBackend)
        assertNull(plan.failure)
    }

    @Test
    fun selectsCpuWhenVulkanProbeIsUnavailable() {
        val plan = NcnnExecutionPolicy.plan(requirements, device(vulkanBackendReady = false))

        assertTrue(plan.isSupported)
        assertEquals(NcnnBackend.CPU, plan.primaryBackend)
        assertNull(plan.fallbackBackend)
    }

    @Test
    fun callerCanPreferCpuEvenWhenVulkanIsReady() {
        val plan = NcnnExecutionPolicy.plan(
            requirements = requirements,
            device = device(vulkanBackendReady = true),
            preferVulkan = false,
        )

        assertEquals(NcnnBackend.CPU, plan.primaryBackend)
        assertNull(plan.fallbackBackend)
    }

    @Test
    fun missingNativeRuntimeFailsClosed() {
        val plan = NcnnExecutionPolicy.plan(requirements, device(runtimeLoaded = false))

        assertFalse(plan.isSupported)
        assertNull(plan.primaryBackend)
        assertEquals(NcnnEligibilityFailure.RUNTIME_UNAVAILABLE, plan.failure)
    }

    @Test
    fun unsupportedAbiFailsClosed() {
        val plan = NcnnExecutionPolicy.plan(
            requirements,
            device(supportedAbis = setOf("armeabi-v7a")),
        )

        assertFalse(plan.isSupported)
        assertEquals(NcnnEligibilityFailure.UNSUPPORTED_ABI, plan.failure)
    }

    @Test
    fun unknownRamFailsClosed() {
        val plan = NcnnExecutionPolicy.plan(requirements, device(totalRamMb = 0L))

        assertFalse(plan.isSupported)
        assertEquals(NcnnEligibilityFailure.RAM_UNAVAILABLE, plan.failure)
    }

    @Test
    fun insufficientRamFailsClosedAtTheModelSpecificFloor() {
        val allowed = NcnnExecutionPolicy.plan(requirements, device(totalRamMb = 4_096))
        val denied = NcnnExecutionPolicy.plan(requirements, device(totalRamMb = 4_095))

        assertTrue(allowed.isSupported)
        assertFalse(denied.isSupported)
        assertEquals(NcnnEligibilityFailure.INSUFFICIENT_RAM, denied.failure)
    }

    @Test
    fun unknownAppHeapFailsClosed() {
        val plan = NcnnExecutionPolicy.plan(requirements, device(appHeapMb = 0))

        assertFalse(plan.isSupported)
        assertEquals(NcnnEligibilityFailure.APP_HEAP_UNAVAILABLE, plan.failure)
    }

    @Test
    fun insufficientAppHeapFailsClosedAtTheModelSpecificFloor() {
        val allowed = NcnnExecutionPolicy.plan(requirements, device(appHeapMb = 256))
        val denied = NcnnExecutionPolicy.plan(requirements, device(appHeapMb = 255))

        assertTrue(allowed.isSupported)
        assertFalse(denied.isSupported)
        assertEquals(NcnnEligibilityFailure.INSUFFICIENT_APP_HEAP, denied.failure)
    }

    @Test
    fun requirementsRejectInvalidModelMetadata() {
        val invalidRam = runCatching {
            NcnnModelRequirements("invalid", 0, 128)
        }
        val invalidAbi = runCatching {
            NcnnModelRequirements("invalid", 1_024, 128, emptySet())
        }

        assertTrue(invalidRam.isFailure)
        assertTrue(invalidAbi.isFailure)
    }
}
