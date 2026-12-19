package ai.sakana.aura.gallery.data.agent

/** Why Aura releases its in-memory local language-model session. */
enum class AgentModelUnloadReason(val statusLabel: String) {
    IDLE_TIMEOUT("idle timeout"),
    APP_BACKGROUND("app moved to background"),
    MEMORY_PRESSURE("Android memory pressure"),
    NAVIGATION("Agent screen closed"),
    MANUAL("manually unloaded"),
}

internal object AgentModelUnloadPolicy {
    const val DEFERRED_UNLOAD_DELAY_MILLIS = 500L

    /** Only ordinary idle cleanup obeys the Keep/30s/90s/5min preference. */
    fun delayMillis(reason: AgentModelUnloadReason, configuredIdleSeconds: Int): Long? =
        if (reason == AgentModelUnloadReason.IDLE_TIMEOUT) {
            configuredIdleSeconds.takeIf { it > 0 }?.coerceAtMost(300)?.times(1_000L)
        } else {
            DEFERRED_UNLOAD_DELAY_MILLIS
        }
}
