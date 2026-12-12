package ai.sakana.aura.gallery.data.agent

import android.content.Context
import ai.sakana.aura.gallery.domain.agent.AgentResponseStyle

/** Small on-device store for non-secret Aura Agent preferences. */
class AgentPreferencesStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun isMemoryEnabled(): Boolean = preferences.getBoolean(KEY_MEMORY_ENABLED, false)
    fun setMemoryEnabled(enabled: Boolean) { preferences.edit().putBoolean(KEY_MEMORY_ENABLED, enabled).apply() }
    fun responseStyle(): AgentResponseStyle =
        AgentResponseStyle.fromStoredValue(preferences.getString(KEY_RESPONSE_STYLE, null))
    fun setResponseStyle(style: AgentResponseStyle) {
        preferences.edit().putString(KEY_RESPONSE_STYLE, style.name).apply()
    }

    fun isCreativeModeEnabled(): Boolean = preferences.getBoolean(KEY_CREATIVE_MODE, true)
    fun setCreativeModeEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_CREATIVE_MODE, enabled).apply()
    }

    /** Zero keeps the engine loaded while the Agent is foregrounded; background memory trims still unload it. */
    fun idleUnloadSeconds(): Int = preferences.getInt(KEY_IDLE_UNLOAD_SECONDS, DEFAULT_IDLE_UNLOAD_SECONDS).coerceIn(0, 300)

    fun setIdleUnloadSeconds(seconds: Int) {
        require(seconds in ALLOWED_IDLE_UNLOAD_SECONDS) { "Choose a supported model idle timeout." }
        preferences.edit().putInt(KEY_IDLE_UNLOAD_SECONDS, seconds).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "aura_agent_preferences"
        const val KEY_MEMORY_ENABLED = "memory_enabled"
        const val KEY_RESPONSE_STYLE = "response_style"
        const val KEY_CREATIVE_MODE = "creative_mode_enabled"
        const val KEY_IDLE_UNLOAD_SECONDS = "model_idle_unload_seconds"
        const val DEFAULT_IDLE_UNLOAD_SECONDS = 90
        val ALLOWED_IDLE_UNLOAD_SECONDS = setOf(0, 30, 90, 300)
    }
}
