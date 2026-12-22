package ai.sakana.aura.gallery.platform

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLocalePolicyTest {
    @Test
    fun keepsSystemDefaultAndSupportedAppLocales() {
        assertEquals("", AppLocalePreferences.normalizeLanguageTag(null))
        assertEquals("", AppLocalePreferences.normalizeLanguageTag(""))
        assertEquals("", AppLocalePreferences.normalizeLanguageTag("system"))
        assertEquals("en", AppLocalePreferences.normalizeLanguageTag("en"))
        assertEquals("en", AppLocalePreferences.normalizeLanguageTag("en-US"))
        assertEquals("ja", AppLocalePreferences.normalizeLanguageTag("ja"))
        assertEquals("ja", AppLocalePreferences.normalizeLanguageTag("ja-JP"))
    }

    @Test
    fun unsupportedLocalesFallBackToSystemDefault() {
        listOf("fr", "de", "zh-Hans", "ar", "xx", "enough").forEach { locale ->
            assertEquals("", AppLocalePreferences.normalizeLanguageTag(locale))
        }
    }
}
