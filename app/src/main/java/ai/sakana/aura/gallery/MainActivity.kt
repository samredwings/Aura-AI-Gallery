package ai.sakana.aura.gallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import ai.sakana.aura.gallery.design.AuraTheme
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.diagnostics.CrashRecoveryStore
import ai.sakana.aura.gallery.diagnostics.PerformanceMetrics
import ai.sakana.aura.gallery.presentation.AuraSplashArtwork
import ai.sakana.aura.gallery.presentation.GalleryRoute
import ai.sakana.aura.gallery.presentation.GalleryViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay

private const val SPLASH_DISPLAY_DURATION_MS = 2_700L
private const val SPLASH_FAILSAFE_MS = 4_100L

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PerformanceMetrics.markUserLaunch()
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        val recoverFromPreviousCrash = CrashRecoveryStore(this).consumeFatalCrash()
        setContent {
            var showCrashRecovery by remember { mutableStateOf(recoverFromPreviousCrash) }
            var showLaunchOverlay by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(SPLASH_FAILSAFE_MS)
                showLaunchOverlay = false
            }
            AuraTheme {
                val viewModel: GalleryViewModel = hiltViewModel()
                Box(modifier = Modifier.fillMaxSize()) {
                    GalleryRoute(viewModel)
                    AnimatedVisibility(
                        visible = showLaunchOverlay,
                        exit = fadeOut(animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)),
                    ) {
                        AuraLaunchOverlay(onFinished = { showLaunchOverlay = false })
                    }
                }
                if (showCrashRecovery) {
                    AlertDialog(
                        onDismissRequest = { showCrashRecovery = false },
                        title = { Text("Aura restarted") },
                        text = { Text("Aura closed unexpectedly last time. Your original photos and videos were not changed. The app has restarted safely; please try the action again.") },
                        confirmButton = {
                            TextButton(onClick = { showCrashRecovery = false }) { Text("Continue") }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AuraLaunchOverlay(onFinished: () -> Unit) {
    LaunchedEffect(onFinished) {
        delay(SPLASH_DISPLAY_DURATION_MS)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onFinished,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AuraSplashArtwork(modifier = Modifier.size(330.dp))
            Spacer(Modifier.height(22.dp))
            Text(
                text = "Aura",
                style = TextStyle(
                    brush = Brush.linearGradient(listOf(AuraTokens.AuraA, AuraTokens.AuraB)),
                    fontFamily = Manrope,
                    fontWeight = FontWeight.Medium,
                    fontSize = 40.sp,
                ),
            )
            Spacer(Modifier.height(7.dp))
            Text(
                text = "AI GALLERY",
                color = AuraTokens.PaperMuted,
                fontFamily = Manrope,
                fontSize = 10.sp,
                letterSpacing = 3.sp,
            )
        }
    }
}
