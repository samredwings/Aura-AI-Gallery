package ai.sakana.aura.gallery.design

import androidx.compose.ui.graphics.Color
import ai.sakana.aura.gallery.platform.AuraThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraColorContrastTest {
    @Test
    fun unsetOrUnknownThemePreferencePreservesDarkAppearance() {
        assertEquals(AuraThemeMode.DARK, AuraThemeMode.fromStorage(null))
        assertEquals(AuraThemeMode.DARK, AuraThemeMode.fromStorage("unknown"))
        assertEquals(AuraThemeMode.SYSTEM, AuraThemeMode.fromStorage("system"))
        assertEquals(AuraThemeMode.LIGHT, AuraThemeMode.fromStorage("light"))
    }

    @Test
    fun customInteractiveTargetsUseAtLeastFortyEightDp() {
        assertEquals(48f, AuraInteractionTokens.MinimumTouchTarget.value, 0f)
    }

    @Test
    fun smallMetadataTypographyDoesNotFallBelowTwelveSp() {
        assertEquals(12f, AuraTypography.labelSmall.fontSize.value, 0f)
    }

    @Test
    fun faintTextTokenMeetsNormalTextContrastInBothThemes() {
        assertReadableMetadata(AuraPalettes.Dark, "dark")
        assertReadableMetadata(AuraPalettes.Light, "light")
    }

    @Test
    fun lightThemeActionAccentsMeetAaContrastOnWhite() {
        listOf(
            "primary" to AuraPalettes.Light.safelight,
            "secondary" to AuraPalettes.Light.auraA,
            "tertiary" to AuraPalettes.Light.auraB,
        ).forEach { (role, color) ->
            val ratio = contrastRatio(color, Color.White)
            assertTrue(
                "$role must meet 4.5:1 on white (actual ${"%.2f".format(ratio)}:1)",
                ratio >= 4.5,
            )
        }
    }

    private fun assertReadableMetadata(palette: AuraPalette, themeName: String) {
        listOf(
            "background" to palette.void,
            "surface 1" to palette.surface1,
            "surface 2" to palette.surface2,
            "surface 3" to palette.surface3,
        ).forEach { (surfaceName, surface) ->
            val ratio = contrastRatio(palette.paperFaint, surface)
            assertTrue(
                "$themeName PaperFaint must meet 4.5:1 on $surfaceName (actual ${"%.2f".format(ratio)}:1)",
                ratio >= 4.5,
            )
        }
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val first = relativeLuminance(foreground)
        val second = relativeLuminance(background)
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linear(channel: Float): Double {
            val value = channel.toDouble()
            return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
        }

        return 0.2126 * linear(color.red) +
            0.7152 * linear(color.green) +
            0.0722 * linear(color.blue)
    }
}
