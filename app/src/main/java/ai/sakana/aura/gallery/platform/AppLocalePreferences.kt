package ai.sakana.aura.gallery.platform

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Per-app language preference. Android 13+ delegates to LocaleManager; older
 * releases receive a configuration context before Activity creation.
 */
object AppLocalePreferences {
    private const val STORE = "aura_app_preferences"
    private const val KEY_LANGUAGE_TAG = "app_language_tag"
    private val SUPPORTED = setOf("", "en", "ja")

    fun normalizeLanguageTag(languageTag: String?): String {
        val normalized = languageTag.orEmpty().trim().lowercase(Locale.ROOT)
        return when {
            normalized.isBlank() || normalized == "system" -> ""
            normalized == "en" || normalized.startsWith("en-") -> "en"
            normalized == "ja" || normalized.startsWith("ja-") -> "ja"
            else -> ""
        }
    }

    fun selectedLanguageTag(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val tags = runCatching {
                context.getSystemService(LocaleManager::class.java)?.applicationLocales?.toLanguageTags()
            }.getOrNull()
            if (tags != null) return normalizeLanguageTag(tags)
        }
        return normalizeLanguageTag(
            context.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE)
                .getString(KEY_LANGUAGE_TAG, ""),
        )
    }

    fun selectLanguage(context: Context, languageTag: String) {
        val normalized = normalizeLanguageTag(languageTag)
        context.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE_TAG, normalized)
            .apply()
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching {
                context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                    if (normalized.isBlank()) LocaleList.getEmptyLocaleList()
                    else LocaleList.forLanguageTags(normalized)
            }
        }
        if (Build.VERSION.SDK_INT < 33) {
            context.findActivity()?.recreate()
        }
    }

    fun wrapBaseContext(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val tag = normalizeLanguageTag(
            base.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE)
                .getString(KEY_LANGUAGE_TAG, ""),
        )
        if (tag.isBlank()) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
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
