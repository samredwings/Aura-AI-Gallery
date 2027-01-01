package ai.sakana.aura.gallery.platform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration

enum class AuraThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorage(value: String?): AuraThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

/** Persists the appearance choice independently from the app-language setting. */
object AppThemePreferences {
    private const val STORE = "aura_app_preferences"
    private const val KEY_THEME_MODE = "app_theme_mode"

    fun selectedTheme(context: Context): AuraThemeMode =
        AuraThemeMode.fromStorage(
            context.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE)
                .getString(KEY_THEME_MODE, AuraThemeMode.DARK.storageValue),
        )

    fun selectTheme(context: Context, mode: AuraThemeMode) {
        if (selectedTheme(context) == mode) return
        context.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME_MODE, mode.storageValue)
            .apply()
        context.findActivity()?.recreate()
    }

    fun resolveDarkTheme(mode: AuraThemeMode, configuration: Configuration): Boolean =
        when (mode) {
            AuraThemeMode.DARK -> true
            AuraThemeMode.LIGHT -> false
            AuraThemeMode.SYSTEM ->
                (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }

    private fun Context.findActivity(): Activity? {
        var current: Context = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            val next = current.baseContext
            if (next === current) break
            current = next
        }
        return current as? Activity
    }
}
