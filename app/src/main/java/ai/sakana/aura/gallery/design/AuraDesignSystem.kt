package ai.sakana.aura.gallery.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ai.sakana.aura.gallery.R

/**
 * Ultra Instinct "Angelic Gray" Design System.
 *
 * Balances deep obsidian-slate foundations with layered high/low-opacity
 * silver-gray veils, soft hairline borders, and crisp typographic contrast.
 */
object AuraTokens {
    val Void = Color(0xFF0B0D11)
    val Surface1 = Color(0xFF12151B)
    val Surface2 = Color(0xFF191D25)
    val Surface3 = Color(0xFF212630)

    val Paper = Color(0xFFF2F4F8)
    val PaperMuted = Color(0xFFB8C0CC)
    val PaperFaint = Color(0xFF949DAC)

    // Angelic Gray / Silver primary accent (replaces Royal Blue)
    val Safelight = Color(0xFFD6DEE9)
    val InkOnAccent = Color(0xFF0D1117)
    val AuraA = Color(0xFFC2CCDA)
    val AuraB = Color(0xFFE5EAF2)

    // Mixed high / low opacity Angelic Gray glass & veil layers
    val GlassHigh = Color(0xFF232833).copy(alpha = 0.88f)
    val GlassMid = Color(0xFF1A1E27).copy(alpha = 0.74f)
    val GlassLow = Color(0xFF141820).copy(alpha = 0.52f)

    val AngelicVeilHigh = Color(0xFFE4EAF2).copy(alpha = 0.22f)
    val AngelicVeilMid = Color(0xFFD6DEE9).copy(alpha = 0.13f)
    val AngelicVeilLow = Color(0xFFC8D2E0).copy(alpha = 0.06f)

    val Hairline = Color(0xFFE4EAF2).copy(alpha = 0.10f)
    val HairlineStrong = Color(0xFFE4EAF2).copy(alpha = 0.22f)

    val ErrorSoft = Color(0xFFEB7B84)
}

val InstrumentSerif = FontFamily(Font(R.font.instrument_serif))
val Manrope = FontFamily(
    Font(R.font.manrope, weight = FontWeight.Normal),
    Font(R.font.manrope, weight = FontWeight.Medium),
    Font(R.font.manrope, weight = FontWeight.SemiBold),
    Font(R.font.manrope, weight = FontWeight.Bold),
    Font(R.font.manrope, weight = FontWeight.ExtraBold),
)
val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono, weight = FontWeight.Normal),
    Font(R.font.jetbrains_mono, weight = FontWeight.Medium),
)

/** Shared component radii; screens may use smaller geometry only for dense media overlays. */
object AuraShapeTokens {
    val Compact = RoundedCornerShape(8.dp)
    val Control = RoundedCornerShape(12.dp)
    val Card = RoundedCornerShape(16.dp)
    val Sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val Hero = RoundedCornerShape(28.dp)
}

object AuraElevationTokens {
    val None: Dp = 0.dp
    val Raised: Dp = 2.dp
    val Floating: Dp = 6.dp
    val Overlay: Dp = 12.dp
}

/** Centralized timing values so motion can be tuned and disabled consistently. */
object AuraMotionTokens {
    const val InstantMillis = 0
    const val ShortMillis = 120
    const val StandardMillis = 220
    const val EmphasizedMillis = 360
}

/** Minimum accessible target size for custom interactive surfaces. */
object AuraInteractionTokens {
    val MinimumTouchTarget = 48.dp
}

/** Material defaults derived from the shared Aura geometry. */
internal val AuraMaterialShapes = Shapes(
    extraSmall = AuraShapeTokens.Compact,
    small = AuraShapeTokens.Compact,
    medium = AuraShapeTokens.Control,
    large = AuraShapeTokens.Card,
    extraLarge = AuraShapeTokens.Sheet,
)

internal val AuraTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = InstrumentSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.5).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = InstrumentSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = InstrumentSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 30.sp,
        lineHeight = 34.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.85.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        letterSpacing = 1.1.sp,
        fontFeatureSettings = "tnum",
    ),
)

private val AuraColorScheme = darkColorScheme(
    primary = AuraTokens.Safelight,
    onPrimary = AuraTokens.InkOnAccent,
    secondary = AuraTokens.AuraA,
    onSecondary = AuraTokens.InkOnAccent,
    tertiary = AuraTokens.AuraB,
    background = AuraTokens.Void,
    onBackground = AuraTokens.Paper,
    surface = AuraTokens.Surface1,
    onSurface = AuraTokens.Paper,
    surfaceVariant = AuraTokens.Surface2,
    onSurfaceVariant = AuraTokens.PaperMuted,
    outline = AuraTokens.PaperFaint,
    error = AuraTokens.ErrorSoft,
)

@Composable
fun AuraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AuraColorScheme,
        typography = AuraTypography,
        shapes = AuraMaterialShapes,
        content = content,
    )
}
