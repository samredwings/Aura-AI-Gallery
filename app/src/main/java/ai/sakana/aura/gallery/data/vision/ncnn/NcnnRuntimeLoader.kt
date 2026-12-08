package ai.sakana.aura.gallery.data.vision.ncnn

/** Native runtime status is intentionally lazy; loading NCNN must never happen during app startup. */
internal sealed interface NcnnRuntimeProbe {
    data class Ready(
        val release: String,
        val cpuCount: Int,
        val vulkanDeviceCount: Int,
    ) : NcnnRuntimeProbe

    data class Unavailable(
        val reason: NcnnRuntimeUnavailableReason,
    ) : NcnnRuntimeProbe
}

internal enum class NcnnRuntimeUnavailableReason {
    NATIVE_LIBRARY_MISSING,
    RELEASE_MISMATCH,
    CPU_BACKEND_UNAVAILABLE,
}

/**
 * Loads the JNI bridge only when an NCNN feature explicitly asks for it.
 *
 * A failed probe is cached for this process. An app without the native bridge therefore stays
 * usable, and no class initializer can crash normal gallery launch.
 */
internal object NcnnRuntimeLoader {
    const val EXPECTED_RELEASE = "20261020"
    private const val LIBRARY_NAME = "aura_ncnn"

    @Volatile
    private var cachedProbe: NcnnRuntimeProbe? = null

    @Synchronized
    fun probe(): NcnnRuntimeProbe {
        cachedProbe?.let { return it }

        val result = try {
            System.loadLibrary(LIBRARY_NAME)
            val release = NcnnNativeBridge.nativeRuntimeVersion()
            val cpuCount = NcnnNativeBridge.nativeCpuCount()
            val vulkanDeviceCount = NcnnNativeBridge.nativeVulkanDeviceCount().coerceAtLeast(0)

            when {
                release != EXPECTED_RELEASE ->
                    NcnnRuntimeProbe.Unavailable(NcnnRuntimeUnavailableReason.RELEASE_MISMATCH)
                cpuCount <= 0 ->
                    NcnnRuntimeProbe.Unavailable(NcnnRuntimeUnavailableReason.CPU_BACKEND_UNAVAILABLE)
                else -> NcnnRuntimeProbe.Ready(
                    release = release,
                    cpuCount = cpuCount,
                    vulkanDeviceCount = vulkanDeviceCount,
                )
            }
        } catch (_: LinkageError) {
            NcnnRuntimeProbe.Unavailable(NcnnRuntimeUnavailableReason.NATIVE_LIBRARY_MISSING)
        } catch (_: SecurityException) {
            NcnnRuntimeProbe.Unavailable(NcnnRuntimeUnavailableReason.NATIVE_LIBRARY_MISSING)
        }

        cachedProbe = result
        return result
    }
}

/** Keep this object name and native method names stable; R8 rules mirror the JNI exports. */
internal object NcnnNativeBridge {
    external fun nativeRuntimeVersion(): String
    external fun nativeCpuCount(): Int
    external fun nativeVulkanDeviceCount(): Int
}
