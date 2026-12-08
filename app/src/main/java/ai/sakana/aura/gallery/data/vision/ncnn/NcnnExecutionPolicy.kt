package ai.sakana.aura.gallery.data.vision.ncnn

/**
 * Runtime capability snapshot supplied by the Android/native integration layer.
 *
 * [vulkanBackendReady] must come from an actual NCNN Vulkan initialization/device probe. It
 * must never be inferred from the device model, GPU vendor, Vulkan feature declaration or ABI.
 */
data class NcnnDeviceProfile(
    val totalRamMb: Long,
    val appHeapMb: Int,
    val supportedAbis: Set<String>,
    val runtimeLoaded: Boolean,
    val vulkanBackendReady: Boolean,
)

/** Per-model limits. Do not use one global device floor for every vision model. */
data class NcnnModelRequirements(
    val modelId: String,
    val minimumRamMb: Long,
    val minimumAppHeapMb: Int,
    val supportedAbis: Set<String> = setOf("arm64-v8a", "x86_64"),
) {
    init {
        require(modelId.isNotBlank()) { "NCNN model ID must not be blank." }
        require(minimumRamMb > 0L) { "NCNN model RAM requirement must be positive." }
        require(minimumAppHeapMb > 0) { "NCNN model app-heap requirement must be positive." }
        require(supportedAbis.isNotEmpty()) { "NCNN model must declare at least one supported ABI." }
    }
}

enum class NcnnBackend {
    CPU,
    VULKAN,
}

enum class NcnnEligibilityFailure {
    RUNTIME_UNAVAILABLE,
    UNSUPPORTED_ABI,
    RAM_UNAVAILABLE,
    INSUFFICIENT_RAM,
    APP_HEAP_UNAVAILABLE,
    INSUFFICIENT_APP_HEAP,
}

/**
 * A resolved backend plan. An unavailable plan has no primary backend and a typed failure;
 * callers must not try to initialize native inference from an unavailable plan.
 *
 * CPU is exposed as the fallback only when Vulkan was selected as the primary backend.
 */
data class NcnnExecutionPlan(
    val primaryBackend: NcnnBackend?,
    val fallbackBackend: NcnnBackend? = null,
    val failure: NcnnEligibilityFailure? = null,
) {
    val isSupported: Boolean
        get() = primaryBackend != null && failure == null

    companion object {
        fun unavailable(failure: NcnnEligibilityFailure) = NcnnExecutionPlan(
            primaryBackend = null,
            fallbackBackend = null,
            failure = failure,
        )
    }
}

/**
 * Pure device/model policy. This class deliberately has no Android or JNI dependency so every
 * eligibility and backend-routing decision can be tested on the JVM.
 */
object NcnnExecutionPolicy {
    fun plan(
        requirements: NcnnModelRequirements,
        device: NcnnDeviceProfile,
        preferVulkan: Boolean = true,
    ): NcnnExecutionPlan {
        if (!device.runtimeLoaded) {
            return NcnnExecutionPlan.unavailable(NcnnEligibilityFailure.RUNTIME_UNAVAILABLE)
        }

        if (device.supportedAbis.intersect(requirements.supportedAbis).isEmpty()) {
            return NcnnExecutionPlan.unavailable(NcnnEligibilityFailure.UNSUPPORTED_ABI)
        }

        if (device.totalRamMb <= 0L) {
            return NcnnExecutionPlan.unavailable(NcnnEligibilityFailure.RAM_UNAVAILABLE)
        }

        if (device.totalRamMb < requirements.minimumRamMb) {
            return NcnnExecutionPlan.unavailable(NcnnEligibilityFailure.INSUFFICIENT_RAM)
        }

        if (device.appHeapMb <= 0) {
            return NcnnExecutionPlan.unavailable(NcnnEligibilityFailure.APP_HEAP_UNAVAILABLE)
        }

        if (device.appHeapMb < requirements.minimumAppHeapMb) {
            return NcnnExecutionPlan.unavailable(NcnnEligibilityFailure.INSUFFICIENT_APP_HEAP)
        }

        return if (preferVulkan && device.vulkanBackendReady) {
            NcnnExecutionPlan(
                primaryBackend = NcnnBackend.VULKAN,
                fallbackBackend = NcnnBackend.CPU,
            )
        } else {
            NcnnExecutionPlan(primaryBackend = NcnnBackend.CPU)
        }
    }
}
