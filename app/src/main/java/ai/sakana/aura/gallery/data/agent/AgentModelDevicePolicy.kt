package ai.sakana.aura.gallery.data.agent

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Device facts used for conservative local-model eligibility checks. */
data class AgentDeviceProfile(
    val totalRamMb: Long,
    val appHeapMb: Int,
    val supportedAbis: Set<String>,
    val availableRamMb: Long = 0L,
    val isLowMemory: Boolean = false,
)

data class AgentModelCompatibility(
    val isSupported: Boolean,
    val reason: String? = null,
)

/**
 * Eligibility is deliberately conservative. Passing these static checks is not a promise of
 * runtime speed or thermal behavior; it prevents known low-memory and 32-bit configurations
 * from starting model downloads or native inference.
 */
object AgentModelDevicePolicy {
    fun evaluate(spec: AgentModelSpec, profile: AgentDeviceProfile): AgentModelCompatibility {
        if (profile.supportedAbis.intersect(spec.supportedAbis).isEmpty()) {
            val required = spec.supportedAbis.sorted().joinToString(" or ")
            val actual = profile.supportedAbis.sorted().joinToString().ifBlank { "none" }
            return AgentModelCompatibility(
                false,
                "${spec.displayName} needs a supported 64-bit CPU ABI ($required). This device exposes: $actual.",
            )
        }

        if (profile.totalRamMb < spec.minimumRamMb.toLong()) {
            val required = formatGiB(spec.minimumRamMb.toLong())
            val detected = if (profile.totalRamMb <= 0L) "could not be determined" else formatGiB(profile.totalRamMb)
            return AgentModelCompatibility(
                false,
                "${spec.displayName} requires at least $required device RAM; this device reports $detected.",
            )
        }

        if (profile.appHeapMb < spec.minimumAppHeapMb) {
            return AgentModelCompatibility(
                false,
                "${spec.displayName} requires an Android app heap of at least ${spec.minimumAppHeapMb} MB; this device allows ${profile.appHeapMb} MB.",
            )
        }

        if (spec.minimumAvailableRamMb > 0 && profile.isLowMemory) {
            return AgentModelCompatibility(false, "Android reports low-memory pressure. Close other apps or unload large models before loading ${spec.displayName}.")
        }
        if (spec.minimumAvailableRamMb > 0 && profile.availableRamMb > 0L &&
            profile.availableRamMb < spec.minimumAvailableRamMb.toLong()
        ) {
            return AgentModelCompatibility(
                false,
                "${spec.displayName} needs about ${spec.minimumAvailableRamMb} MB of currently available RAM; this device has ${profile.availableRamMb} MB free. Unload other models or close other apps and retry.",
            )
        }
        return AgentModelCompatibility(true)
    }

    private fun formatGiB(megabytes: Long): String =
        String.format(java.util.Locale.ROOT, "%.1f GB", megabytes / 1_024.0)
}

/** Reads device-wide RAM and process heap information without starting either native model. */
internal object AgentDeviceProfileReader {
    fun read(context: Context): AgentDeviceProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        val totalRamMb = if (memoryInfo.totalMem > 0L) memoryInfo.totalMem / (1024L * 1024L) else 0L
        val availableRamMb = if (memoryInfo.availMem > 0L) memoryInfo.availMem / (1024L * 1024L) else 0L
        return AgentDeviceProfile(
            totalRamMb = totalRamMb,
            appHeapMb = activityManager?.memoryClass ?: 0,
            supportedAbis = Build.SUPPORTED_ABIS.toSet(),
            availableRamMb = availableRamMb,
            isLowMemory = memoryInfo.lowMemory,
        )
    }
}
