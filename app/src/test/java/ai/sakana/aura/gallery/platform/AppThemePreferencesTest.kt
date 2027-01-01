package ai.sakana.aura.gallery.platform

import android.content.res.Configuration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemePreferencesTest {
    @Test
    fun systemModeFollowsTheDeviceNightConfiguration() {
        val day = Configuration().apply {
            uiMode = Configuration.UI_MODE_NIGHT_NO
        }
        val night = Configuration().apply {
            uiMode = Configuration.UI_MODE_NIGHT_YES
        }

        assertFalse(AppThemePreferences.resolveDarkTheme(AuraThemeMode.SYSTEM, day))
        assertTrue(AppThemePreferences.resolveDarkTheme(AuraThemeMode.SYSTEM, night))
    }

    @Test
    fun explicitLightAndDarkModesOverrideTheDeviceConfiguration() {
        val day = Configuration().apply {
            uiMode = Configuration.UI_MODE_NIGHT_NO
        }
        val night = Configuration().apply {
            uiMode = Configuration.UI_MODE_NIGHT_YES
        }

        assertFalse(AppThemePreferences.resolveDarkTheme(AuraThemeMode.LIGHT, night))
        assertTrue(AppThemePreferences.resolveDarkTheme(AuraThemeMode.DARK, day))
    }

    @Test
    fun unrecognizedStoredModesFallBackToDarkForExistingInstallCompatibility() {
        assertTrue(AppThemePreferences.resolveDarkTheme(AuraThemeMode.fromStorage("unexpected"), Configuration()))
    }
}
