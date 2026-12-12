package ai.sakana.aura.gallery

import androidx.activity.ComponentActivity
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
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
import ai.sakana.aura.gallery.presentation.GalleryRoute
import ai.sakana.aura.gallery.presentation.GalleryViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay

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
                delay(1800)
                showLaunchOverlay = false
            }
            AuraTheme {
                val viewModel: GalleryViewModel = hiltViewModel()
                Box(modifier = Modifier.fillMaxSize()) {
                    GalleryRoute(viewModel)
                    AnimatedVisibility(
                        visible = showLaunchOverlay,
                        exit = fadeOut(animationSpec = tween(durationMillis = 360)),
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

@androidx.compose.runtime.Composable
private fun AuraLaunchOverlay(onFinished: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "aura-launch-pulse")
    val logoScale by pulse.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "logo-scale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0D11))
            .clickable(onClick = onFinished),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = "Aura AI Gallery logo",
                modifier = Modifier.size(142.dp).scale(logoScale),
            )
            Spacer(Modifier.height(22.dp))
            Text(
                "A U R A",
                color = AuraTokens.Paper,
                fontFamily = Manrope,
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                letterSpacing = 5.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "AI GALLERY",
                color = AuraTokens.PaperMuted,
                fontFamily = Manrope,
                fontSize = 10.sp,
                letterSpacing = 3.sp,
            )
        }
        Text(
            "ANGELIC GRAY",
            modifier = Modifier.align(Alignment.BottomCenter),
            color = AuraTokens.PaperFaint,
            fontFamily = Manrope,
            fontSize = 9.sp,
            letterSpacing = 2.2.sp,
        )
    }
}
