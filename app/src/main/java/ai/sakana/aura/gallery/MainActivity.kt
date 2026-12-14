package ai.sakana.aura.gallery

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.Surface
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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

private const val SPLASH_PLAYBACK_SPEED = 1.6f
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
    val context = LocalContext.current
    var videoReady by remember { mutableStateOf(false) }
    val playerRef = remember { mutableStateOf<MediaPlayer?>(null) }
    val surfaceRef = remember { mutableStateOf<Surface?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            releasePlayer(playerRef.value)
            playerRef.value = null
            runCatching { surfaceRef.value?.release() }
            surfaceRef.value = null
        }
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
        if (!videoReady) {
            SplashPoster()
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                            val surface = Surface(surfaceTexture)
                            surfaceRef.value = surface
                            val player = MediaPlayer()
                            playerRef.value = player
                            runCatching {
                                player.setDataSource(
                                    ctx,
                                    Uri.parse("android.resource://${ctx.packageName}/${R.raw.aura_splash}"),
                                )
                                player.setSurface(surface)
                                player.isLooping = false
                                player.setVolume(0f, 0f)
                                player.setOnPreparedListener { prepared ->
                                    runCatching {
                                        prepared.setPlaybackParams(
                                            prepared.playbackParams.setSpeed(SPLASH_PLAYBACK_SPEED),
                                        )
                                    }
                                    videoReady = true
                                    prepared.start()
                                }
                                player.setOnCompletionListener { onFinished() }
                                player.setOnErrorListener { failedPlayer, _, _ ->
                                    videoReady = false
                                    releasePlayer(failedPlayer)
                                    if (playerRef.value === failedPlayer) playerRef.value = null
                                    true
                                }
                                player.prepareAsync()
                            }.onFailure {
                                videoReady = false
                                releasePlayer(player)
                                if (playerRef.value === player) playerRef.value = null
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

                        override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                            releasePlayer(playerRef.value)
                            playerRef.value = null
                            runCatching { surfaceRef.value?.release() }
                            surfaceRef.value = null
                            videoReady = false
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
                }
            },
        )
    }
}

@Composable
private fun SplashPoster() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_orb),
            contentDescription = "Aura AI Gallery logo",
            modifier = Modifier.size(172.dp),
        )
        Spacer(Modifier.height(18.dp))
        Text(
            "A U R A",
            color = AuraTokens.Paper,
            fontFamily = Manrope,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            letterSpacing = 5.sp,
        )
        Spacer(Modifier.height(7.dp))
        Text(
            "AI GALLERY",
            color = AuraTokens.PaperMuted,
            fontFamily = Manrope,
            fontSize = 10.sp,
            letterSpacing = 3.sp,
        )
    }
}

private fun releasePlayer(player: MediaPlayer?) {
    if (player == null) return
    runCatching { player.stop() }
    runCatching { player.release() }
}
