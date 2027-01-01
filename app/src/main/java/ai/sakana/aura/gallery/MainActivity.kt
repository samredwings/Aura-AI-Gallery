package ai.sakana.aura.gallery

import android.os.Bundle
import android.app.ActivityManager
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import ai.sakana.aura.gallery.design.AuraTheme
import ai.sakana.aura.gallery.platform.AppLocalePreferences
import ai.sakana.aura.gallery.platform.AppThemePreferences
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
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppLocalePreferences.wrapBaseContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PerformanceMetrics.markUserLaunch()
        (getSystemService(ACTIVITY_SERVICE) as? ActivityManager)?.let { activityManager ->
            PerformanceMetrics.recordDeviceMemoryProfile(
                isLowRamDevice = activityManager.isLowRamDevice,
                memoryClassMb = activityManager.memoryClass,
                largeMemoryClassMb = activityManager.largeMemoryClass,
            )
        }
        val themeMode = AppThemePreferences.selectedTheme(this)
        val darkTheme = AppThemePreferences.resolveDarkTheme(themeMode, resources.configuration)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
        val recoverFromPreviousCrash = CrashRecoveryStore(this).consumeFatalCrash()
        setContent {
            var showCrashRecovery by remember { mutableStateOf(recoverFromPreviousCrash) }
            var showLaunchOverlay by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(SPLASH_FAILSAFE_MS)
                showLaunchOverlay = false
            }
            AuraTheme(darkTheme = darkTheme) {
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
                        title = { Text(stringResource(R.string.crash_recovery_title)) },
                        text = { Text(stringResource(R.string.crash_recovery_message)) },
                        confirmButton = {
                            TextButton(onClick = { showCrashRecovery = false }) {
                                Text(stringResource(R.string.action_continue))
                            }
                        },
                    )
                }
            }
        }
    }
}

private const val SPLASH_FAILSAFE_MS = 4_200L

@Composable
private fun AuraLaunchOverlay(onFinished: () -> Unit) {
    val context = LocalContext.current
    var videoAspectRatio by remember { mutableFloatStateOf(9f / 16f) }
    var videoReady by remember { mutableStateOf(false) }
    val playerRef = remember { mutableStateOf<MediaPlayer?>(null) }
    val surfaceRef = remember { mutableStateOf<Surface?>(null) }

    fun releasePlayback() {
        val player = playerRef.value
        playerRef.value = null
        if (player != null) {
            runCatching { player.stop() }
            runCatching { player.setOnPreparedListener(null) }
            runCatching { player.setOnCompletionListener(null) }
            runCatching { player.setOnErrorListener(null) }
            runCatching { player.release() }
        }
        surfaceRef.value?.let { runCatching { it.release() } }
        surfaceRef.value = null
    }

    LaunchedEffect(onFinished) {
        delay(SPLASH_FAILSAFE_MS)
        onFinished()
    }
    DisposableEffect(Unit) {
        onDispose { releasePlayback() }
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
        Image(
            painter = painterResource(id = R.drawable.aura_splash_still),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(videoAspectRatio),
            factory = { viewContext ->
                TextureView(viewContext).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surfaceTexture: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) {
                            val surface = Surface(surfaceTexture)
                            val player = MediaPlayer()
                            surfaceRef.value = surface
                            playerRef.value = player
                            runCatching {
                                player.setDataSource(
                                    viewContext,
                                    Uri.parse("android.resource://${context.packageName}/${R.raw.aura_splash}"),
                                )
                                player.setSurface(surface)
                                player.isLooping = false
                                player.setVolume(0f, 0f)
                                player.setOnPreparedListener { prepared ->
                                    if (prepared.videoWidth > 0 && prepared.videoHeight > 0) {
                                        videoAspectRatio =
                                            prepared.videoWidth.toFloat() / prepared.videoHeight.toFloat()
                                    }
                                    videoReady = true
                                    prepared.start()
                                }
                                player.setOnCompletionListener { onFinished() }
                                player.setOnErrorListener { _, _, _ ->
                                    onFinished()
                                    true
                                }
                                player.prepareAsync()
                            }.onFailure {
                                releasePlayback()
                                onFinished()
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) = Unit

                        override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                            releasePlayback()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
                }
            },
        )
        TextButton(
            onClick = onFinished,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Text("Skip intro")
        }
    }
}
