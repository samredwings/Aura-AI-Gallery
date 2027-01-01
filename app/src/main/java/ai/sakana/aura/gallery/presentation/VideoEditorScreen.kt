package ai.sakana.aura.gallery.presentation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.AuraInteractionTokens
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.editing.VideoEditOperation
import ai.sakana.aura.gallery.domain.editing.VideoEditRequestRules
import ai.sakana.aura.gallery.domain.editing.VideoMaskCoordinateMapper
import ai.sakana.aura.gallery.domain.editing.NormalizedVideoPoint
import ai.sakana.aura.gallery.domain.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlin.math.max

private data class VideoPreviewInfo(
    val durationMillis: Long,
    val frame: Bitmap,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val rotationDegrees: Int,
)

private data class VideoFilmstripFrame(
    val timeMillis: Long,
    val bitmap: Bitmap,
)

@Composable
internal fun VideoEditorScreen(
    item: MediaItem,
    viewModel: VideoEditorViewModel,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    var durationMillis by remember(item.contentUri) { mutableStateOf(item.durationMillis) }
    var playheadMillis by remember(item.contentUri) { mutableStateOf(0L) }
    var startMillis by remember(item.contentUri) { mutableStateOf(0L) }
    var endMillis by remember(item.contentUri) { mutableStateOf(item.durationMillis) }
    var previewFrame by remember(item.contentUri) { mutableStateOf<Bitmap?>(null) }
    var filmstripFrames by remember(item.contentUri) { mutableStateOf<List<VideoFilmstripFrame>>(emptyList()) }
    var sourceWidth by remember(item.contentUri) { mutableStateOf(0) }
    var sourceHeight by remember(item.contentUri) { mutableStateOf(0) }
    var sourceRotationDegrees by remember(item.contentUri) { mutableStateOf(0) }
    var selectedOperation by remember(item.contentUri) { mutableStateOf(VideoEditOperation.TEXT_REMOVE) }
    var replacementText by remember(item.contentUri) { mutableStateOf("") }
    var strokes by remember(item.contentUri) { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var activeStroke by remember(item.contentUri) { mutableStateOf<List<Offset>>(emptyList()) }
    var brushWidthFraction by remember(item.contentUri) { mutableStateOf(0.018f) }
    var speedStartFactor by remember(item.contentUri) { mutableStateOf(0.75f) }
    var speedEndFactor by remember(item.contentUri) { mutableStateOf(1.75f) }
    var replacementAudioUri by rememberSaveable(item.contentUri) { mutableStateOf<String?>(null) }
    var overlayVideoUri by rememberSaveable(item.contentUri) { mutableStateOf<String?>(null) }
    var overlayPosition by rememberSaveable(item.contentUri) { mutableStateOf("bottom_right") }
    var overlaySizeFraction by rememberSaveable(item.contentUri) { mutableStateOf(0.3f) }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            replacementAudioUri = uri.toString()
        }
    }
    val overlayPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            overlayVideoUri = uri.toString()
        }
    }
    var frameError by remember(item.contentUri) { mutableStateOf<String?>(null) }

    LaunchedEffect(item.contentUri) { viewModel.refreshConfiguration() }
    LaunchedEffect(item.contentUri, durationMillis) {
        if (durationMillis > 0L) {
            filmstripFrames = loadVideoFilmstrip(context, item.contentUri.toUri(), durationMillis)
        }
    }
    LaunchedEffect(item.contentUri, playheadMillis) {
        // Coalesce rapid scrub updates so native frame extraction is not started for every slider tick.
        kotlinx.coroutines.delay(70)
        val result = loadVideoFrame(context, item.contentUri.toUri(), playheadMillis)
        result.onSuccess { loaded ->
            durationMillis = loaded.durationMillis
            sourceWidth = loaded.sourceWidth
            sourceHeight = loaded.sourceHeight
            sourceRotationDegrees = loaded.rotationDegrees
            if (endMillis == 0L) endMillis = loaded.durationMillis
            previewFrame = loaded.frame
            frameError = null
            // Do not recycle a bitmap that may still be referenced by Compose's renderer; GC reclaims it.
        }.onFailure { error ->
            frameError = error.message ?: "Aura couldn't preview this video."
        }
    }
    LaunchedEffect(state.savedVideoUri) {
        state.savedVideoUri?.takeIf(String::isNotBlank)?.let(onSaved)
    }
    DisposableEffect(item.contentUri) {
        onDispose {
            // The renderer may retain the last frame briefly; do not recycle a displayed bitmap here.
            viewModel.cancelProcessing()
        }
    }
    val sourceSizeSupported = VideoMaskCoordinateMapper.isSupportedSourceSize(sourceWidth, sourceHeight)
    val requestValidationError = VideoEditRequestRules.validate(
        durationMillis = durationMillis,
        startMillis = startMillis,
        endMillis = endMillis,
        operation = selectedOperation,
        hasMask = strokes.isNotEmpty() || activeStroke.isNotEmpty(),
        replacementText = replacementText,
        anchorMillis = playheadMillis,
        speedStart = speedStartFactor,
        speedEnd = speedEndFactor,
        hasAudioTrack = !replacementAudioUri.isNullOrBlank(),
        hasOverlayVideo = !overlayVideoUri.isNullOrBlank(),
        overlayPosition = overlayPosition,
        overlaySizeFraction = overlaySizeFraction,
    )
    BackHandler { viewModel.cancelProcessing(); onBack() }

    // Keep the navigation-button strip black while constraining all editor content
    // above it, so the Apply/Save row remains fully reachable on three-button Android.
    Column(
        Modifier.fillMaxSize()
            .background(Color.Black)
            .navigationBarsPadding()
            .background(AuraTokens.Void),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding()
                .heightIn(min = 46.dp)
                .padding(horizontal = 8.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { viewModel.cancelProcessing(); onBack() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = AuraTokens.Paper)
            }
            Text(
                "Video Studio",
                modifier = Modifier.weight(1f),
                color = AuraTokens.Paper,
                fontFamily = InstrumentSerif,
                fontSize = 22.sp,
                maxLines = 1,
            )
            Icon(Icons.Outlined.Movie, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 15.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.reviewVideoPath != null) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(item.displayName ?: "Selected video", color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("REVIEW EDITED VIDEO", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 0.8.sp)
                Text(
                    "Preview the complete result before saving it. The original is unchanged and the result is still temporary.",
                    color = AuraTokens.PaperMuted,
                    fontFamily = Manrope,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                )
                AndroidView(
                    factory = { viewContext ->
                        VideoView(viewContext).apply {
                            tag = state.reviewVideoPath
                            setMediaController(MediaController(viewContext).also { controller -> controller.setAnchorView(this) })
                            setVideoURI(Uri.fromFile(File(state.reviewVideoPath!!)))
                            setOnPreparedListener { player -> player.isLooping = true; start() }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black),
                    update = { player ->
                        val path = state.reviewVideoPath
                        if (path != null && player.tag != path) {
                            player.tag = path
                            player.setVideoURI(Uri.fromFile(File(path)))
                            player.setOnPreparedListener { mediaPlayer -> mediaPlayer.isLooping = true; player.start() }
                        }
                    },
                )
                state.message?.let {
                    Text(it, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp)
                }
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp)
                }
                if (state.isProcessing) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = AuraTokens.Safelight)
                        Spacer(Modifier.width(8.dp))
                        Text("SAVING REVIEWED COPY", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = viewModel::discardReviewedResult,
                        enabled = !state.isProcessing,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("DISCARD", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 9.sp)
                    }
                    Button(
                        onClick = viewModel::saveReviewedResult,
                        enabled = !state.isProcessing,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void),
                    ) {
                        Text(if (state.isProcessing) "SAVING…" else "SAVE NEW COPY", fontFamily = JetBrainsMono, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
                }
            } else {
                Column(
                    modifier = Modifier.weight(0.50f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(item.displayName ?: "Selected video", color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (previewFrame != null && !previewFrame!!.isRecycled) {
                val frame = previewFrame!!
                val ratio = frame.width.toFloat() / max(1, frame.height).toFloat()
                Box(
                    Modifier.fillMaxWidth().weight(1f).heightIn(min = 112.dp, max = 230.dp)
                        .clip(RoundedCornerShape(12.dp)).background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.fillMaxWidth().heightIn(max = 230.dp)
                            .aspectRatio(ratio, matchHeightConstraintsFirst = true),
                    ) {
                        Image(
                            bitmap = frame.asImageBitmap(),
                            contentDescription = "Video frame at ${formatVideoTime(playheadMillis)}",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillBounds,
                        )
                        if (selectedOperation.requiresMask) {
                            Canvas(
                                Modifier.fillMaxSize().pointerInput(frame, selectedOperation) {
                                    detectDragGestures(
                                        onDragStart = { point ->
                                            activeStroke = listOf(Offset(point.x / size.width, point.y / size.height))
                                        },
                                        onDrag = { change, _ ->
                                            activeStroke = activeStroke + Offset(
                                                (change.position.x / size.width).coerceIn(0f, 1f),
                                                (change.position.y / size.height).coerceIn(0f, 1f),
                                            )
                                        },
                                        onDragEnd = {
                                            if (activeStroke.isNotEmpty()) strokes = strokes + listOf(activeStroke)
                                            activeStroke = emptyList()
                                        },
                                        onDragCancel = { activeStroke = emptyList() },
                                    )
                                },
                            ) {
                                (strokes + listOfNotNull(activeStroke.takeIf { it.isNotEmpty() })).forEach { points ->
                                    val lineWidth = size.minDimension * brushWidthFraction
                                    if (points.size == 1) {
                                        drawCircle(Color(0xAAFF5D67), lineWidth / 2f, Offset(points.first().x * size.width, points.first().y * size.height))
                                    } else {
                                        val path = Path().apply {
                                            moveTo(points.first().x * size.width, points.first().y * size.height)
                                            points.drop(1).forEach { point -> lineTo(point.x * size.width, point.y * size.height) }
                                        }
                                        drawPath(path, Color(0xAAFF5D67), style = androidx.compose.ui.graphics.drawscope.Stroke(width = lineWidth, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Box(
                    Modifier.fillMaxWidth().weight(1f).heightIn(min = 112.dp, max = 230.dp)
                        .clip(RoundedCornerShape(12.dp)).background(AuraTokens.Surface1),
                    contentAlignment = Alignment.Center,
                ) {
                    if (frameError == null) CircularProgressIndicator(color = AuraTokens.Safelight)
                    else Text(frameError.orEmpty(), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                }
            }

            if (filmstripFrames.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    filmstripFrames.forEach { sample ->
                        val selectedFrame = kotlin.math.abs(sample.timeMillis - playheadMillis) <=
                            (durationMillis / (filmstripFrames.size * 2)).coerceAtLeast(1L)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                onClick = { playheadMillis = sample.timeMillis },
                                shape = RoundedCornerShape(7.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    if (selectedFrame) 2.dp else 1.dp,
                                    if (selectedFrame) AuraTokens.Safelight else AuraTokens.Hairline,
                                ),
                            ) {
                                Image(
                                    bitmap = sample.bitmap.asImageBitmap(),
                                    contentDescription = "Frame at ${formatVideoTime(sample.timeMillis)}",
                                    modifier = Modifier.width(72.dp).height(42.dp),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                            Text(
                                formatVideoTime(sample.timeMillis),
                                color = if (selectedFrame) AuraTokens.Safelight else AuraTokens.PaperFaint,
                                fontFamily = JetBrainsMono,
                                fontSize = 7.sp,
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("FRAME PREVIEW", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                Text("${formatVideoTime(playheadMillis)} / ${formatVideoTime(durationMillis)}", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp)
            }
            if (durationMillis > 0L) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = { playheadMillis = (playheadMillis - 33L).coerceAtLeast(0L) },
                        modifier = Modifier.size(AuraInteractionTokens.MinimumTouchTarget),
                        enabled = playheadMillis > 0L,
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Previous frame", tint = AuraTokens.Paper)
                    }
                    Slider(
                        modifier = Modifier.weight(1f),
                        value = playheadMillis.toFloat().coerceIn(0f, durationMillis.toFloat()),
                        onValueChange = { playheadMillis = it.toLong().coerceIn(0L, durationMillis) },
                        valueRange = 0f..durationMillis.toFloat(),
                    )
                    IconButton(
                        onClick = { playheadMillis = (playheadMillis + 33L).coerceAtMost(durationMillis) },
                        modifier = Modifier.size(AuraInteractionTokens.MinimumTouchTarget),
                        enabled = playheadMillis < durationMillis,
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "Next frame", tint = AuraTokens.Paper)
                    }
                }
            }
                }

                Row(
                    modifier = Modifier.weight(0.34f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier.width(102.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("TOOLS", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
                        VideoEditOperation.entries.forEach { operation ->
                            val selected = selectedOperation == operation
                            Surface(
                                onClick = {
                                    selectedOperation = operation
                                    strokes = emptyList()
                                    activeStroke = emptyList()
                                    if (operation == VideoEditOperation.AUDIO_REPLACE) {
                                        startMillis = 0L
                                        endMillis = durationMillis
                                    }
                                },
                                color = if (selected) AuraTokens.Safelight.copy(alpha = 0.18f) else AuraTokens.Surface1,
                                shape = RoundedCornerShape(10.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (selected) AuraTokens.Safelight else AuraTokens.Hairline,
                                ),
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 9.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = when (operation) {
                                            VideoEditOperation.TEXT_REMOVE, VideoEditOperation.TEXT_REPLACE -> Icons.Outlined.TextFields
                                            VideoEditOperation.LIGHT_FIX -> Icons.Outlined.Brightness6
                                            VideoEditOperation.RESTORE -> Icons.Outlined.DeleteSweep
                                            VideoEditOperation.ENHANCE, VideoEditOperation.UPSCALE -> Icons.Outlined.AutoFixHigh
                                            VideoEditOperation.SPEED_RAMP -> Icons.Outlined.Timelapse
                                            VideoEditOperation.AUDIO_REPLACE -> Icons.Outlined.MusicNote
                                            VideoEditOperation.PIP_OVERLAY -> Icons.Outlined.PictureInPictureAlt
                                        },
                                        contentDescription = null,
                                        tint = if (selected) AuraTokens.Safelight else AuraTokens.PaperMuted,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Text(
                                        operation.title,
                                        color = if (selected) AuraTokens.Paper else AuraTokens.PaperMuted,
                                        fontFamily = Manrope,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 2,
                                        lineHeight = 10.sp,
                                    )
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Text(
                            selectedOperation.title.uppercase(),
                            color = AuraTokens.Paper,
                            fontFamily = Manrope,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                        Text(
                            selectedOperation.description,
                            color = AuraTokens.PaperMuted,
                            fontFamily = Manrope,
                            fontSize = 10.sp,
                            lineHeight = 15.sp,
                        )
                    if (durationMillis > 0L && selectedOperation != VideoEditOperation.AUDIO_REPLACE) {
                        Text("EDIT RANGE · ${formatVideoTime(startMillis)} — ${formatVideoTime(endMillis)}", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        Text("Start", color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 10.sp)
                        Slider(value = startMillis.toFloat().coerceIn(0f, durationMillis.toFloat()), onValueChange = {
                            startMillis = it.toLong().coerceIn(0L, (endMillis - 500L).coerceAtLeast(0L))
                        }, valueRange = 0f..durationMillis.toFloat())
                        Text("End", color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 10.sp)
                        Slider(value = endMillis.toFloat().coerceIn(0f, durationMillis.toFloat()), onValueChange = {
                            endMillis = it.toLong().coerceIn((startMillis + 500L).coerceAtMost(durationMillis), durationMillis)
                        }, valueRange = 0f..durationMillis.toFloat())
                    } else if (durationMillis > 0L) {
                        Text("FULL VIDEO · SOUNDTRACK REPLACEMENT", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
            if (sourceWidth > 0 && !sourceSizeSupported) {
                Text("This source is ${sourceWidth}×${sourceHeight}. Colab supports source frames up to 2560 px per edge and 4.2 MP; choose a smaller video.", color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 10.sp)
            }
            requestValidationError?.let { validation ->
                Text(validation, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp)
            }

            if (selectedOperation.requiresMask) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("PAINT THE GLYPHS — NOT A BLUR BOX", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    TextButton(onClick = { strokes = emptyList(); activeStroke = emptyList() }) {
                        Text("CLEAR MASK", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                }
                Text(
                    "Scrub to a clear frame, trace the actual letter strokes, then apply. Aura tracks that selection through the chosen range with optical flow and reconstructs each affected frame. Review the exported result for fast cuts, occlusion or motion blur.",
                    color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 14.sp,
                )
                Text("BRUSH WIDTH · ${(brushWidthFraction * 100).toInt()}%", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                Slider(value = brushWidthFraction, onValueChange = { brushWidthFraction = it }, valueRange = 0.006f..0.045f)
            }
            if (selectedOperation == VideoEditOperation.PIP_OVERLAY) {
                Text(
                    "Choose a second video to place over the base clip. The overlay is active only during the selected edit range; its own audio is ignored and the base soundtrack is preserved.",
                    color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 14.sp,
                )
                OutlinedButton(
                    onClick = { overlayPicker.launch(arrayOf("video/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isProcessing,
                ) {
                    Icon(Icons.Outlined.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (overlayVideoUri == null) "CHOOSE OVERLAY VIDEO" else "OVERLAY VIDEO SELECTED",
                        fontFamily = JetBrainsMono, fontSize = 9.sp, maxLines = 1,
                    )
                }
                Text("POSITION", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("top_left", "top_right", "bottom_left", "bottom_right").forEach { position ->
                        val label = when (position) {
                            "top_left" -> "TL"
                            "top_right" -> "TR"
                            "bottom_left" -> "BL"
                            else -> "BR"
                        }
                        Surface(
                            onClick = { overlayPosition = position },
                            color = if (overlayPosition == position) AuraTokens.Safelight.copy(alpha = 0.2f) else AuraTokens.Surface1,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(label, modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                                color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 10.sp)
                        }
                    }
                }
                Text("OVERLAY SIZE · " + (overlaySizeFraction * 100).toInt() + "%", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                Slider(
                    value = overlaySizeFraction,
                    onValueChange = { overlaySizeFraction = it },
                    valueRange = 0.15f..0.45f,
                )
                Text("Maximum upload size: 60 MiB. The selected clip is sent only after you tap Apply.",
                    color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp)
            }
            if (selectedOperation == VideoEditOperation.AUDIO_REPLACE) {
                Text(
                    "Choose an audio file to replace the soundtrack for the entire video. Aura keeps the original picture stream unchanged and trims or repeats the chosen track to match the video duration.",
                    color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 14.sp,
                )
                OutlinedButton(
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isProcessing,
                ) {
                    Icon(Icons.Outlined.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (replacementAudioUri == null) "CHOOSE AUDIO TRACK" else "AUDIO TRACK SELECTED",
                        fontFamily = JetBrainsMono, fontSize = 9.sp, maxLines = 1,
                    )
                }
                Text(
                    if (replacementAudioUri == null) "A track is required. Maximum upload size: 30 MiB."
                    else "Selected audio is uploaded only after you tap Apply.",
                    color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp,
                )
            }
            if (selectedOperation == VideoEditOperation.SPEED_RAMP) {
                Text("SPEED RAMP · SELECTED RANGE ONLY", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                Text(
                    "The motion eases between these speeds across the selected range. Video and source audio stay synchronized; everything outside the range remains at normal speed.",
                    color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 14.sp,
                )
                Text("START SPEED · " + "%.2f".format(speedStartFactor) + "×", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                Slider(value = speedStartFactor, onValueChange = { speedStartFactor = it }, valueRange = 0.5f..2f)
                Text("END SPEED · " + "%.2f".format(speedEndFactor) + "×", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                Slider(value = speedEndFactor, onValueChange = { speedEndFactor = it }, valueRange = 0.5f..2f)
            }
            if (selectedOperation == VideoEditOperation.TEXT_REPLACE) {
                OutlinedTextField(
                    value = replacementText,
                    onValueChange = { replacementText = it.take(VideoEditRequestRules.MAX_REPLACEMENT_LENGTH) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Replacement text") },
                    supportingText = { Text("Up to 160 characters") },
                    singleLine = true,
                )
            }

            state.message?.let { Text(it, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 14.sp) }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 10.sp) }
            Spacer(Modifier.height(6.dp))
                    }
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 2.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    if (state.isProcessing) {
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = AuraTokens.Safelight)
                            Text("PROCESSING VIDEO", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        }
                        OutlinedButton(
                            onClick = viewModel::cancelProcessing,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("CANCEL", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 9.sp)
                        }
                    } else {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("ORIGINAL PRESERVED", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                            Text("Saves a separate MP4 copy", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 8.sp)
                        }
                        Button(
                            onClick = {
                                val mask = if (selectedOperation.requiresMask) createMaskBitmap(
                                    sourceWidth, sourceHeight, sourceRotationDegrees, strokes, brushWidthFraction,
                                ) else null
                                viewModel.applyEdit(item, durationMillis, selectedOperation, startMillis, endMillis, playheadMillis, replacementText, mask, speedStartFactor, speedEndFactor, replacementAudioUri, overlayVideoUri, overlayPosition, overlaySizeFraction)
                            },
                            enabled = previewFrame != null && durationMillis > 0L && sourceSizeSupported && requestValidationError == null,
                            modifier = Modifier.weight(1.25f),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("APPLY EDIT", fontFamily = JetBrainsMono, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private suspend fun loadVideoFilmstrip(
    context: Context,
    uri: Uri,
    durationMillis: Long,
    frameCount: Int = 8,
): List<VideoFilmstripFrame> = withContext(Dispatchers.IO) {
    if (durationMillis <= 0L || frameCount < 2) return@withContext emptyList()
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        (0 until frameCount).mapNotNull { index ->
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val timestamp = (durationMillis * index / (frameCount - 1)).coerceIn(0L, durationMillis)
            val bitmap = getFilmstripFrame(retriever, timestamp) ?: return@mapNotNull null
            VideoFilmstripFrame(timestamp, bitmap)
        }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    } finally {
        runCatching { retriever.release() }
    }
}

private fun getFilmstripFrame(retriever: MediaMetadataRetriever, timeMillis: Long): Bitmap? {
    val timeMicros = timeMillis.coerceAtLeast(0L) * 1_000L
    return if (android.os.Build.VERSION.SDK_INT >= 27) {
        retriever.getScaledFrameAtTime(timeMicros, MediaMetadataRetriever.OPTION_CLOSEST, 192, 108)
    } else {
        retriever.getFrameAtTime(timeMicros, MediaMetadataRetriever.OPTION_CLOSEST)?.let { source ->
            val scale = minOf(1f, 192f / max(source.width, source.height))
            if (scale == 1f) source else Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true,
            ).also { source.recycle() }
        }
    }
}

private suspend fun loadVideoFrame(context: Context, uri: Uri, timeMillis: Long): Result<VideoPreviewInfo> = withContext(Dispatchers.IO) {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            ?: throw IllegalStateException("Video duration could not be read.")
        val sourceWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            ?: throw IllegalStateException("Video frame width could not be read.")
        val sourceHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            ?: throw IllegalStateException("Video frame height could not be read.")
        val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val frame = getPreviewFrame(retriever, timeMillis)
            ?: throw IllegalStateException("This video did not provide a preview frame.")
        Result.success(VideoPreviewInfo(duration, frame, sourceWidth, sourceHeight, rotation))
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    } finally {
        runCatching { retriever.release() }
    }
}

private fun getPreviewFrame(retriever: MediaMetadataRetriever, timeMillis: Long): Bitmap? {
    val timeMicros = timeMillis.coerceAtLeast(0L) * 1_000L
    return if (android.os.Build.VERSION.SDK_INT >= 27) {
        retriever.getScaledFrameAtTime(timeMicros, MediaMetadataRetriever.OPTION_CLOSEST, 1280, 1280)
    } else {
        retriever.getFrameAtTime(timeMicros, MediaMetadataRetriever.OPTION_CLOSEST)?.let { source ->
            val scale = minOf(1f, 1280f / max(source.width, source.height))
            if (scale == 1f) source else Bitmap.createScaledBitmap(
                source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true,
            ).also { source.recycle() }
        }
    }
}

internal fun createMaskBitmap(
    sourceWidth: Int,
    sourceHeight: Int,
    previewRotationDegrees: Int,
    strokes: List<List<Offset>>,
    brushWidthFraction: Float,
): Bitmap? {
    if (sourceWidth <= 0 || sourceHeight <= 0 || strokes.isEmpty()) return null
    val mask = Bitmap.createBitmap(sourceWidth, sourceHeight, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(mask)
    canvas.drawColor(android.graphics.Color.BLACK)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
        strokeWidth = minOf(sourceWidth, sourceHeight) * brushWidthFraction.coerceIn(0.006f, 0.045f)
    }
    strokes.forEach { points ->
        if (points.size == 1) {
            val dotPaint = AndroidPaint(paint).apply { style = AndroidPaint.Style.FILL }
            val point = mapVideoPoint(points.first(), previewRotationDegrees)
            canvas.drawCircle(point.x * sourceWidth, point.y * sourceHeight, paint.strokeWidth / 2f, dotPaint)
        } else {
            val path = AndroidPath().apply {
                val first = mapVideoPoint(points.first(), previewRotationDegrees)
                moveTo(first.x * sourceWidth, first.y * sourceHeight)
                points.drop(1).forEach { point ->
                    val mapped = mapVideoPoint(point, previewRotationDegrees)
                    lineTo(mapped.x * sourceWidth, mapped.y * sourceHeight)
                }
            }
            canvas.drawPath(path, paint)
        }
    }
    return mask
}

private fun mapVideoPoint(point: Offset, rotationDegrees: Int): Offset {
    val encoded = VideoMaskCoordinateMapper.toEncodedFrame(
        NormalizedVideoPoint(point.x, point.y), rotationDegrees,
    )
    return Offset(encoded.x, encoded.y)
}

private fun formatVideoTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1_000L
    return "%02d:%02d".format(seconds / 60L, seconds % 60L)
}
