package ai.sakana.aura.gallery.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
 * Mastered Ultra Instinct direction: obsidian foundations, pearl-silver
 * highlights, a restrained periwinkle-blue aura, and crisp readable contrast.
 * The character influence is expressed through color and motion, not copied art.
 */
/**
 * Immutable design palettes. The selected palette is copied into AuraTokens
 * before the Compose tree is rendered, preserving the existing token API for
 * all screens while allowing the complete UI to switch palettes consistently.
 */
internal data class AuraPalette(
    val void: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val paper: Color,
    val paperMuted: Color,
    val paperFaint: Color,
    val safelight: Color,
    val inkOnAccent: Color,
    val auraA: Color,
    val auraB: Color,
    val glassHigh: Color,
    val glassMid: Color,
    val glassLow: Color,
    val angelicVeilHigh: Color,
    val angelicVeilMid: Color,
    val angelicVeilLow: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val errorSoft: Color,
)

internal object AuraPalettes {
    val Dark = AuraPalette(
        void = Color(0xFF0B0D12),
        surface1 = Color(0xFF131720),
        surface2 = Color(0xFF1A202B),
        surface3 = Color(0xFF252D3A),
        paper = Color(0xFFF3F5FA),
        paperMuted = Color(0xFFC0C7D3),
        paperFaint = Color(0xFFA3ACBB),
        safelight = Color(0xFFDDE4EF),
        inkOnAccent = Color(0xFF111722),
        auraA = Color(0xFFB9B8E8),
        auraB = Color(0xFFB7D8F7),
        glassHigh = Color(0xFF252D3A).copy(alpha = 0.90f),
        glassMid = Color(0xFF1B2330).copy(alpha = 0.78f),
        glassLow = Color(0xFF141B26).copy(alpha = 0.56f),
        angelicVeilHigh = Color(0xFFDCE7FA).copy(alpha = 0.22f),
        angelicVeilMid = Color(0xFFC9D8F0).copy(alpha = 0.13f),
        angelicVeilLow = Color(0xFFB9CBE5).copy(alpha = 0.06f),
        hairline = Color(0xFFDCE7FA).copy(alpha = 0.11f),
        hairlineStrong = Color(0xFFDCE7FA).copy(alpha = 0.24f),
        errorSoft = Color(0xFFEB7B84),
    )

    val Light = AuraPalette(
        void = Color(0xFFF7F8FC),
        surface1 = Color(0xFFFFFFFF),
        surface2 = Color(0xFFF0F3F8),
        surface3 = Color(0xFFE7ECF4),
        paper = Color(0xFF162133),
        paperMuted = Color(0xFF3C4B60),
        paperFaint = Color(0xFF52637A),
        // Silver/slate retains the Angelic Gray identity while preserving
        // WCAG AA contrast on light surfaces.
        safelight = Color(0xFF44536A),
        inkOnAccent = Color(0xFFFFFFFF),
        auraA = Color(0xFF5B588F),
        auraB = Color(0xFF315D84),
        glassHigh = Color(0xFFFFFFFF).copy(alpha = 0.94f),
        glassMid = Color(0xFFEDF2F8).copy(alpha = 0.90f),
        glassLow = Color(0xFFE3EAF4).copy(alpha = 0.84f),
        angelicVeilHigh = Color(0xFF536C91).copy(alpha = 0.10f),
        angelicVeilMid = Color(0xFF536C91).copy(alpha = 0.07f),
        angelicVeilLow = Color(0xFF536C91).copy(alpha = 0.04f),
        hairline = Color(0xFF36475D).copy(alpha = 0.12f),
        hairlineStrong = Color(0xFF36475D).copy(alpha = 0.26f),
        errorSoft = Color(0xFFB3261E),
    )
}

/**
 * Compatibility token façade used throughout the app. MainActivity selects
 * the palette before rendering; existing screens therefore keep their layout
 * and component structure while all shared surfaces and text colors adapt.
 */
object AuraTokens {
    @Volatile private var palette: AuraPalette = AuraPalettes.Dark

    internal fun applyTheme(darkTheme: Boolean) {
        palette = if (darkTheme) AuraPalettes.Dark else AuraPalettes.Light
    }

    val Void: Color get() = palette.void
    val Surface1: Color get() = palette.surface1
    val Surface2: Color get() = palette.surface2
    val Surface3: Color get() = palette.surface3
    val Paper: Color get() = palette.paper
    val PaperMuted: Color get() = palette.paperMuted
    val PaperFaint: Color get() = palette.paperFaint
    val Safelight: Color get() = palette.safelight
    val InkOnAccent: Color get() = palette.inkOnAccent
    val AuraA: Color get() = palette.auraA
    val AuraB: Color get() = palette.auraB
    val GlassHigh: Color get() = palette.glassHigh
    val GlassMid: Color get() = palette.glassMid
    val GlassLow: Color get() = palette.glassLow
    val AngelicVeilHigh: Color get() = palette.angelicVeilHigh
    val AngelicVeilMid: Color get() = palette.angelicVeilMid
    val AngelicVeilLow: Color get() = palette.angelicVeilLow
    val Hairline: Color get() = palette.hairline
    val HairlineStrong: Color get() = palette.hairlineStrong
    val ErrorSoft: Color get() = palette.errorSoft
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

private fun auraDarkColorScheme() = darkColorScheme(
    primary = AuraTokens.Safelight,
    onPrimary = AuraTokens.InkOnAccent,
    primaryContainer = AuraTokens.Surface3,
    onPrimaryContainer = AuraTokens.Paper,
    secondary = AuraTokens.AuraA,
    onSecondary = AuraTokens.InkOnAccent,
    secondaryContainer = Color(0xFF302F4A),
    onSecondaryContainer = Color(0xFFE8E6FF),
    tertiary = AuraTokens.AuraB,
    onTertiary = AuraTokens.InkOnAccent,
    tertiaryContainer = Color(0xFF24384C),
    onTertiaryContainer = Color(0xFFE2F1FF),
    background = AuraTokens.Void,
    onBackground = AuraTokens.Paper,
    surface = AuraTokens.Surface1,
    onSurface = AuraTokens.Paper,
    surfaceVariant = AuraTokens.Surface2,
    onSurfaceVariant = AuraTokens.PaperMuted,
    outline = AuraTokens.PaperFaint,
    outlineVariant = AuraTokens.HairlineStrong,
    error = AuraTokens.ErrorSoft,
)

private fun auraLightColorScheme() = lightColorScheme(
    primary = AuraTokens.Safelight,
    onPrimary = AuraTokens.InkOnAccent,
    primaryContainer = AuraTokens.Surface3,
    onPrimaryContainer = AuraTokens.Paper,
    secondary = AuraTokens.AuraA,
    onSecondary = AuraTokens.InkOnAccent,
    secondaryContainer = Color(0xFFE8E6F6),
    onSecondaryContainer = Color(0xFF282646),
    tertiary = AuraTokens.AuraB,
    onTertiary = AuraTokens.InkOnAccent,
    tertiaryContainer = Color(0xFFE3EFF8),
    onTertiaryContainer = Color(0xFF18364F),
    background = AuraTokens.Void,
    onBackground = AuraTokens.Paper,
    surface = AuraTokens.Surface1,
    onSurface = AuraTokens.Paper,
    surfaceVariant = AuraTokens.Surface2,
    onSurfaceVariant = AuraTokens.PaperMuted,
    outline = AuraTokens.PaperFaint,
    outlineVariant = AuraTokens.HairlineStrong,
    error = AuraTokens.ErrorSoft,
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

@Composable
fun AuraTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    AuraTokens.applyTheme(darkTheme)
    MaterialTheme(
        colorScheme = if (darkTheme) auraDarkColorScheme() else auraLightColorScheme(),
        typography = AuraTypography,
        shapes = AuraMaterialShapes,
        content = content,
    )
}
