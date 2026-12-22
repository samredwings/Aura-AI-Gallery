package ai.sakana.aura.gallery.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraColorContrastTest {
    @Test
    fun customInteractiveTargetsUseAtLeastFortyEightDp() {
        assertEquals(48f, AuraInteractionTokens.MinimumTouchTarget.value, 0f)
    }

    @Test
    fun smallMetadataTypographyDoesNotFallBelowTwelveSp() {
        assertEquals(12f, AuraTypography.labelSmall.fontSize.value, 0f)
    }

    @Test
    fun faintTextTokenMeetsNormalTextContrastOnEveryDarkSurface() {
        listOf(
            "void" to AuraTokens.Void,
            "surface 2" to AuraTokens.Surface2,
            "surface 3" to AuraTokens.Surface3,
        ).forEach { (surfaceName, surface) ->
            val ratio = contrastRatio(AuraTokens.PaperFaint, surface)
            assertTrue(
                "PaperFaint must meet 4.5:1 on $surfaceName (actual ${"%.2f".format(ratio)}:1)",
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
