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

    private companion object {
        const val PREFERENCES_NAME = "aura_agent_preferences"
        const val KEY_MEMORY_ENABLED = "memory_enabled"
        const val KEY_RESPONSE_STYLE = "response_style"
    }
}
