package ai.sakana.aura.gallery.presentation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import android.graphics.BitmapFactory
import androidx.compose.runtime.remember
import ai.sakana.aura.gallery.R

/**
 * Crisp, native splash artwork composed from the original transparent brand layers.
 * This replaces the low-bitrate 720p video while retaining the established 2.7s launch.
 */
@Composable
internal fun AuraSplashArtwork(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Decode the WebP layers directly. Compose's painterResource image path casts
    // drawable resources to BitmapDrawable, which fails for these WebP resources
    // on Android 15 even though BitmapFactory can decode them correctly.
    val flames = remember(context) {
        requireNotNull(BitmapFactory.decodeResource(context.resources, R.drawable.aura_energy_flames)) {
            "Unable to decode Aura splash energy flames"
        }.asImageBitmap()
    }
    val ring = remember(context) {
        requireNotNull(BitmapFactory.decodeResource(context.resources, R.drawable.aura_orbital_ring)) {
            "Unable to decode Aura splash orbital ring"
        }.asImageBitmap()
    }
    val orb = remember(context) {
        requireNotNull(BitmapFactory.decodeResource(context.resources, R.drawable.aura_core_orb)) {
            "Unable to decode Aura splash core orb"
        }.asImageBitmap()
    }
    val transition = rememberInfiniteTransition(label = "aura-splash-artwork")
    val ringRotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "aura-ring-rotation",
    )
    val flameScale by transition.animateFloat(
        initialValue = 0.98f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "aura-flame-breathe",
    )
    val flameAlpha by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "aura-flame-glow",
    )
    val orbScale by transition.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.025f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "aura-core-pulse",
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Image(
            bitmap = flames,
            contentDescription = "Aura energy flames",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = flameScale
                    scaleY = flameScale
                    alpha = flameAlpha
                },
        )
        Image(
            bitmap = ring,
            contentDescription = "Aura orbital ring",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = ringRotation },
        )
        Image(
            bitmap = orb,
            contentDescription = "Aura core orb",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = orbScale
                    scaleY = orbScale
                },
        )
    }
}
