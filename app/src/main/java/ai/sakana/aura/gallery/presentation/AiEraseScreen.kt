package ai.sakana.aura.gallery.presentation

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.data.export.ExifOrientationTransform
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.editing.AiEraseRequestRules
import ai.sakana.aura.gallery.domain.editing.AiEraseEngine
import ai.sakana.aura.gallery.domain.editing.AiEraseEngineRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.ceil

/** Stores normalized pointer coordinates (not canvas pixels) so brush masks survive rotation/resizing. */
private fun decodeNormalizedEraseStroke(encoded: String): List<androidx.compose.ui.geometry.Offset> =
    if (encoded.isEmpty()) emptyList() else encoded.split(';').mapNotNull { point ->
        val coordinates = point.split(',', limit = 2)
        val x = coordinates.getOrNull(0)?.toFloatOrNull()
        val y = coordinates.getOrNull(1)?.toFloatOrNull()
        if (x == null || y == null || !x.isFinite() || !y.isFinite()) null
        else androidx.compose.ui.geometry.Offset(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
    }

private val NormalizedEraseStrokeSaver: Saver<List<androidx.compose.ui.geometry.Offset>, String> = Saver(
    save = { stroke -> stroke.joinToString(";") { "${it.x},${it.y}" } },
    restore = ::decodeNormalizedEraseStroke,
)

private val NormalizedEraseStrokesSaver: Saver<List<List<androidx.compose.ui.geometry.Offset>>, String> = Saver(
    save = { strokes ->
        val total = strokes.sumOf { it.size }
        val stride = max(1, ceil(total / 6_000f).toInt())
        strokes.joinToString("|") { stroke ->
            stroke.mapIndexedNotNull { index, point ->
                if (index % stride == 0 || index == stroke.lastIndex) "${point.x},${point.y}" else null
            }.joinToString(";")
        }
    },
    restore = { encoded ->
        if (encoded.isEmpty()) emptyList() else encoded.split('|')
            .map(::decodeNormalizedEraseStroke)
            .filter { it.isNotEmpty() }
    },
)

private val NormalizedTextRegionsSaver: Saver<List<NormalizedTextRect>, String> = Saver(
    save = { regions -> regions.joinToString(";") { "${it.left},${it.top},${it.right},${it.bottom}" } },
    restore = { encoded ->
        if (encoded.isEmpty()) emptyList() else encoded.split(';').mapNotNull { region ->
            val values = region.split(',').mapNotNull(String::toFloatOrNull)
            if (values.size != 4 || values.any { !it.isFinite() }) null else {
                val left = values[0].coerceIn(0f, 1f)
                val top = values[1].coerceIn(0f, 1f)
                val right = values[2].coerceIn(left, 1f)
                val bottom = values[3].coerceIn(top, 1f)
                NormalizedTextRect(left, top, right, bottom)
            }
        }
    },
)

@Composable
internal fun AiEraseScreen(
    item: MediaItem,
    modelReady: Boolean,
    modelSupported: Boolean,
    modelCompatibilityMessage: String?,
    viewModel: AiEraseViewModel,
    requestPrompt: String,
    initialRegionPrompt: String = "",
    onBack: () -> Unit,
    onDownloadModel: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val context = LocalContext.current
    val autoDetectText = remember(item.contentUri, requestPrompt) {
        AiEraseRequestRules.shouldAutoDetectText(requestPrompt)
    }
    val eraseState by viewModel.state.collectAsState()
    var selectedEngine by rememberSaveable(item.contentUri) {
        mutableStateOf(if (!modelReady && eraseState.colabConfigured) AiEraseEngine.COLAB_GPU else AiEraseEngine.ON_DEVICE)
    }
    LaunchedEffect(item.contentUri) { viewModel.refreshColabConfiguration() }
    LaunchedEffect(eraseState.savedVersionUri) {
        eraseState.savedVersionUri?.takeIf(String::isNotBlank)?.let(onSaved)
    }
    var bitmap by remember(item.contentUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(item.contentUri) { mutableStateOf<String?>(null) }
    var isDetectingText by remember { mutableStateOf(false) }
    var strokes by rememberSaveable(item.contentUri, stateSaver = NormalizedEraseStrokesSaver) {
        mutableStateOf<List<List<androidx.compose.ui.geometry.Offset>>>(emptyList())
    }
    var activeStroke by rememberSaveable(item.contentUri, stateSaver = NormalizedEraseStrokeSaver) {
        mutableStateOf<List<androidx.compose.ui.geometry.Offset>>(emptyList())
    }
    var textRegions by rememberSaveable(item.contentUri, stateSaver = NormalizedTextRegionsSaver) {
        mutableStateOf<List<NormalizedTextRect>>(emptyList())
    }
    var automaticTextDetectionStarted by rememberSaveable(item.contentUri) { mutableStateOf(false) }
    var regionPrompt by rememberSaveable(item.contentUri, initialRegionPrompt) { mutableStateOf(initialRegionPrompt.take(120)) }
    var showSegmentConsent by rememberSaveable(item.contentUri) { mutableStateOf(false) }

    DisposableEffect(bitmap) {
        val ownedPreview = bitmap
        onDispose { ownedPreview?.let(viewModel::disposePreviewBitmap) }
    }
    DisposableEffect(eraseState.reviewBitmap) {
        val ownedResult = eraseState.reviewBitmap
        onDispose { ownedResult?.let(viewModel::disposeReviewBitmap) }
    }
    DisposableEffect(eraseState.segmentationMask) {
        val ownedMask = eraseState.segmentationMask
        onDispose { ownedMask?.let(viewModel::disposePreviewBitmap) }
    }
    val controlsLocked = eraseState.isProcessing || eraseState.reviewBitmap != null || eraseState.isSegmenting
    var showOriginalDuringReview by remember(item.contentUri) { mutableStateOf(false) }

    LaunchedEffect(item.contentUri) {
        bitmap = null
        loadError = null
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val uri = item.contentUri.toUri()
                val bounds = context.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeStream(input, null, it) }
                } ?: error("The original photo couldn't be opened.")
                val sample = aiEraseSampleSize(bounds.outWidth, bounds.outHeight)
                var decoded = context.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: error("This photo format isn't supported for local AI erase.")
                val orientation = context.contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                } ?: ExifInterface.ORIENTATION_NORMAL
                ExifOrientationTransform.applyAndRecycleSource(decoded, orientation)
            }
        }
        loaded.onSuccess { bitmap = it }.onFailure { loadError = it.message ?: "Unable to load the photo." }
    }

    LaunchedEffect(bitmap, autoDetectText) {
        val source = bitmap
        if (autoDetectText && source != null && !automaticTextDetectionStarted) {
            automaticTextDetectionStarted = true
            isDetectingText = true
            viewModel.detectText(source) { found ->
                textRegions = found
                isDetectingText = false
            }
        }
    }

    BackHandler(onBack = { viewModel.leaveScreen(); onBack() })
    if (showSegmentConsent) {
        AlertDialog(
            onDismissRequest = { showSegmentConsent = false },
            title = { Text("Send photo to find this region?") },
            text = {
                Text(
                    "Aura will upload a resized preview of this selected photo and the target description '$regionPrompt' to the public Hugging Face CLIPSeg Space (taesiri/CLIPSeg) to generate a mask. Your saved Hugging Face token is used for your ZeroGPU quota when available. It returns a selection mask only; it does not edit or save your photo. You can review and refine the mask before inpainting. Cloud inpainting, if chosen later, has a separate confirmation.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSegmentConsent = false
                    bitmap?.let { viewModel.findRegion(it, regionPrompt) }
                }) { Text("UPLOAD & FIND REGION") }
            },
            dismissButton = { TextButton(onClick = { showSegmentConsent = false }) { Text("CANCEL") } },
        )
    }
    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.leaveScreen(); onBack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = AuraTokens.Paper) }
            Column(Modifier.weight(1f)) {
                Text("AI Erase", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 23.sp)
                Text(
                    if (selectedEngine == AiEraseEngine.COLAB_GPU) "COLAB GPU INPAINTING" else "ON-DEVICE INPAINTING",
                    color = AuraTokens.Safelight,
                    fontFamily = JetBrainsMono,
                    fontSize = 8.sp,
                    letterSpacing = 0.8.sp,
                )
            }
            Text("ORIGINAL SAFE", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
        }

        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 15.dp)) {
            when {
                bitmap == null && loadError == null -> Box(Modifier.fillMaxWidth().height(280.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AuraTokens.Safelight) }
                loadError != null -> Text(loadError.orEmpty(), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(18.dp))
                bitmap != null -> {
                    val source = bitmap!!
                    Text("Request: ${requestPrompt.take(180)}", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, lineHeight = 12.sp, modifier = Modifier.padding(vertical = 5.dp))
                    Text("Find a region from a text description, then review and refine the mask. You can also paint manually.", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp, modifier = Modifier.padding(vertical = 5.dp))
                    OutlinedTextField(
                        value = regionPrompt,
                        onValueChange = { value -> if (value.length <= 120 && value.none { it == '\n' || it == '\r' }) regionPrompt = value },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Region to identify") },
                        placeholder = { Text("e.g. the dress, the person, the background") },
                        singleLine = true,
                        enabled = !controlsLocked && !eraseState.isSegmenting,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { showSegmentConsent = true },
                            enabled = !controlsLocked && !eraseState.isSegmenting && regionPrompt.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.padding(end = 5.dp))
                            Text("FIND REGION WITH AI", fontSize = 9.sp)
                        }
                        if (eraseState.segmentationMask != null) {
                            Text("MASK READY", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        }
                    }
                    if (eraseState.isSegmenting) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.height(14.dp), strokeWidth = 2.dp)
                            Text("Uploading the approved preview and finding the region…", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::cancelSegmentation) { Text("CANCEL", color = AuraTokens.Safelight, fontSize = 9.sp) }
                        }
                    }
                    eraseState.segmentationError?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp, modifier = Modifier.padding(vertical = 4.dp))
                    }
                    if (autoDetectText) {
                        Text(
                            when {
                                isDetectingText -> "Scanning for text on this device…"
                                textRegions.isNotEmpty() -> "Found ${textRegions.size} text region(s). Review the highlighted areas before erasing."
                                automaticTextDetectionStarted -> "No text was detected automatically. Paint over the area to remove it."
                                else -> "Text detection will run locally after the photo loads."
                            },
                            color = AuraTokens.Safelight,
                            fontFamily = Manrope,
                            fontSize = 9.sp,
                            lineHeight = 13.sp,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(source.width.toFloat() / source.height).clip(RoundedCornerShape(6.dp)).background(Color.Black),
                    ) {
                        Image(bitmap = source.asImageBitmap(), contentDescription = item.displayName, modifier = Modifier.fillMaxSize())
                        eraseState.segmentationMask?.let { regionMask ->
                            Image(
                                bitmap = regionMask.asImageBitmap(),
                                contentDescription = "AI-proposed region mask; review before applying",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.FillBounds,
                                colorFilter = ColorFilter.tint(Color(0xAAFF5544), BlendMode.SrcIn),
                            )
                        }
                        Canvas(
                            Modifier.fillMaxSize().pointerInput(source, controlsLocked) {
                                if (!controlsLocked) detectDragGestures(
                                    onDragStart = { start ->
                                        activeStroke = listOf(androidx.compose.ui.geometry.Offset(start.x / size.width, start.y / size.height))
                                    },
                                    onDragEnd = { if (activeStroke.isNotEmpty()) { strokes = strokes + listOf(activeStroke); activeStroke = emptyList() } },
                                    onDragCancel = { activeStroke = emptyList() },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        activeStroke = activeStroke + androidx.compose.ui.geometry.Offset(change.position.x / size.width, change.position.y / size.height)
                                    },
                                )
                            },
                        ) {
                            val allStrokes = strokes + listOfNotNull(activeStroke.takeIf { it.isNotEmpty() })
                            val brush = 26.dp.toPx()
                            allStrokes.forEach { points ->
                                val canvasPoints = normalizedEraseStrokeToCanvas(points, size.width, size.height)
                                if (canvasPoints.size == 1) {
                                    drawCircle(Color(0x99FF5544), brush / 2f, canvasPoints.first())
                                } else if (canvasPoints.isNotEmpty()) {
                                    val path = ComposePath().apply {
                                        moveTo(canvasPoints.first().x, canvasPoints.first().y)
                                        canvasPoints.drop(1).forEach { lineTo(it.x, it.y) }
                                    }
                                    drawPath(path, Color(0xAAFF5544), style = androidx.compose.ui.graphics.drawscope.Stroke(brush, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                                }
                            }
                            textRegions.forEach { rect ->
                                drawRect(Color(0x66E0A24A), topLeft = androidx.compose.ui.geometry.Offset(rect.left * size.width, rect.top * size.height), size = androidx.compose.ui.geometry.Size((rect.right - rect.left) * size.width, (rect.bottom - rect.top) * size.height))
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { strokes = emptyList(); activeStroke = emptyList(); textRegions = emptyList(); viewModel.clearResult() }, enabled = !controlsLocked, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.DeleteSweep, null, modifier = Modifier.padding(end = 4.dp))
                            Text("Clear mask", fontSize = 10.sp)
                        }
                        OutlinedButton(onClick = { if (strokes.isNotEmpty()) strokes = strokes.dropLast(1) }, enabled = strokes.isNotEmpty() && !controlsLocked, modifier = Modifier.weight(1f)) { Text("Undo", fontSize = 10.sp) }
                        OutlinedButton(
                            onClick = { isDetectingText = true; viewModel.detectText(source) { found -> textRegions = found; isDetectingText = false } },
                            enabled = !isDetectingText && !controlsLocked,
                            modifier = Modifier.weight(1.2f),
                        ) {
                            if (isDetectingText) CircularProgressIndicator(Modifier.height(14.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Outlined.TextFields, null, modifier = Modifier.padding(end = 4.dp))
                            Text(if (isDetectingText) "Scanning" else "Detect text", fontSize = 10.sp)
                        }
                    }
                    Text("${strokes.size} brush stroke(s) · ${textRegions.size} text region(s)", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, modifier = Modifier.padding(vertical = 7.dp))
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { selectedEngine = AiEraseEngine.ON_DEVICE },
                    enabled = !controlsLocked,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (selectedEngine == AiEraseEngine.ON_DEVICE) AuraTokens.Surface3 else AuraTokens.Void,
                        contentColor = AuraTokens.Paper,
                    ),
                ) { Text("ON-DEVICE", fontSize = 9.sp) }
                OutlinedButton(
                    onClick = { selectedEngine = AiEraseEngine.COLAB_GPU },
                    enabled = !controlsLocked,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (selectedEngine == AiEraseEngine.COLAB_GPU) AuraTokens.Surface3 else AuraTokens.Void,
                        contentColor = AuraTokens.Paper,
                    ),
                ) { Text("COLAB GPU", fontSize = 9.sp) }
            }

            when (selectedEngine) {
                AiEraseEngine.ON_DEVICE -> if (!modelReady) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(AuraTokens.Surface1).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (modelSupported) "LaMa image model not installed" else "LaMa is not supported on this device",
                                color = AuraTokens.Paper,
                                fontFamily = Manrope,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                            )
                            Text(
                                modelCompatibilityMessage ?: "Install the separate 208 MB image model once. Object removal then runs offline.",
                                color = AuraTokens.PaperFaint,
                                fontFamily = Manrope,
                                fontSize = 9.sp,
                            )
                        }
                        if (modelSupported) {
                            Button(onClick = onDownloadModel, colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void)) { Text("Download", fontSize = 9.sp) }
                        }
                    }
                }
                AiEraseEngine.COLAB_GPU -> Text(
                    if (eraseState.colabConfigured) {
                        "Cloud mode uploads this selected image and reviewed mask to your saved Colab GPU endpoint. Aura saves the returned result as a separate copy; the original stays unchanged."
                    } else {
                        "Connect the Colab bridge in Settings before using Cloud GPU. No image is uploaded until you start the cloud action."
                    },
                    color = AuraTokens.PaperFaint,
                    fontFamily = Manrope,
                    fontSize = 9.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(AuraTokens.Surface1).padding(12.dp),
                )
            }
            eraseState.colabStorageError?.takeIf { selectedEngine == AiEraseEngine.COLAB_GPU }?.let { storageError ->
                Text(storageError, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp, modifier = Modifier.padding(vertical = 4.dp))
            }
            eraseState.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 10.sp, modifier = Modifier.padding(vertical = 8.dp)) }
            eraseState.reviewBitmap?.let { resultBitmap ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(AuraTokens.Surface1).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("REVIEW RESULT · ORIGINAL NOT SAVED", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp)
                    Image(
                        bitmap = (if (showOriginalDuringReview) bitmap else resultBitmap)?.asImageBitmap()
                            ?: resultBitmap.asImageBitmap(),
                        contentDescription = if (showOriginalDuringReview) "Original photo" else "AI erase result preview",
                        modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(6.dp)),
                        contentScale = ContentScale.Fit,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showOriginalDuringReview = !showOriginalDuringReview }, enabled = !eraseState.isProcessing, modifier = Modifier.weight(1f)) {
                            Text(if (showOriginalDuringReview) "SHOW RESULT" else "COMPARE ORIGINAL", fontSize = 9.sp)
                        }
                        OutlinedButton(onClick = viewModel::discardResult, enabled = !eraseState.isProcessing, modifier = Modifier.weight(1f)) {
                            Text("DISCARD / REFINE", fontSize = 9.sp)
                        }
                    }
                    Button(onClick = viewModel::acceptResult, enabled = !eraseState.isProcessing, modifier = Modifier.fillMaxWidth()) {
                        Text("SAVE REVIEWED VERSION", fontFamily = JetBrainsMono, fontSize = 9.sp)
                    }
                    Text("Nothing is written to your gallery until you save this reviewed result.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp)
                }
            }
            if (eraseState.isProcessing) {
                Text(
                    "Aura is processing the reviewed mask. Cancel stops the upload or Colab request; the original photo remains unchanged.",
                    color = AuraTokens.PaperMuted,
                    fontFamily = Manrope,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                TextButton(onClick = viewModel::cancelProcessing) {
                    Text("CANCEL AI ERASE", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp)
                }
            }
            eraseState.savedVersionUri?.let { savedUri ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(AuraTokens.Surface1).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text("SAVED · LATEST VERSION", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp)
                    AsyncImage(
                        model = savedUri,
                        contentDescription = "Edited photo result",
                        modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(6.dp)),
                        contentScale = ContentScale.Fit,
                    )
                    Text(
                        "Aura saved and indexed this edited version. The original is unchanged; previous versions stay in Version History.",
                        color = AuraTokens.PaperMuted,
                        fontFamily = Manrope,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }

        val hasMask = eraseState.segmentationMask != null || strokes.isNotEmpty() || textRegions.isNotEmpty() || activeStroke.isNotEmpty()
        val canRunSelectedEngine = AiEraseEngineRules.canRun(
            selectedEngine,
            localModelReady = modelReady,
            colabConfigured = eraseState.colabConfigured,
        )
        Button(
            onClick = {
                val source = bitmap ?: return@Button
                val mask = createMask(
                    source,
                    strokes + listOfNotNull(activeStroke.takeIf { it.isNotEmpty() }),
                    textRegions,
                    eraseState.segmentationMask,
                )
                viewModel.applyErase(item.contentUri, source, mask, requestPrompt, selectedEngine)
            },
            enabled = canRunSelectedEngine && bitmap != null && hasMask && !controlsLocked,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 10.dp).height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void, disabledContainerColor = AuraTokens.Surface3, disabledContentColor = AuraTokens.PaperFaint),
        ) {
            if (eraseState.isProcessing) CircularProgressIndicator(Modifier.height(16.dp), strokeWidth = 2.dp, color = AuraTokens.Void)
            else Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.padding(end = 8.dp))
            Text(
                when {
                    eraseState.reviewBitmap != null -> "REVIEW THE RESULT ABOVE"
                    eraseState.isProcessing && selectedEngine == AiEraseEngine.COLAB_GPU -> "SENDING TO COLAB GPU…"
                    eraseState.isProcessing -> "ERASING LOCALLY…"
                    selectedEngine == AiEraseEngine.COLAB_GPU -> "SEND TO COLAB GPU & REVIEW"
                    else -> "ERASE & REVIEW RESULT"
                },
                fontFamily = JetBrainsMono,
                fontSize = 9.sp,
                letterSpacing = 0.6.sp,
            )
        }
    }
}

/** Converts normalized brush points into the pixel coordinates used by the preview Canvas. */
internal fun normalizedEraseStrokeToCanvas(
    points: List<androidx.compose.ui.geometry.Offset>,
    canvasWidth: Float,
    canvasHeight: Float,
): List<androidx.compose.ui.geometry.Offset> {
    require(canvasWidth > 0f && canvasHeight > 0f) { "The brush canvas must have a positive size." }
    return points.map { point ->
        androidx.compose.ui.geometry.Offset(point.x * canvasWidth, point.y * canvasHeight)
    }
}


internal fun createMask(
    source: Bitmap,
    strokes: List<List<androidx.compose.ui.geometry.Offset>>,
    textRegions: List<NormalizedTextRect>,
    segmentationMask: Bitmap? = null,
): Bitmap {
    val mask = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(mask)
    canvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
    segmentationMask?.takeUnless(Bitmap::isRecycled)?.let { regionMask ->
        canvas.drawBitmap(
            regionMask,
            null,
            RectF(0f, 0f, source.width.toFloat(), source.height.toFloat()),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
        strokeWidth = max(20f, minOf(source.width, source.height) * 0.055f)
    }
    strokes.forEach { points ->
        if (points.isEmpty()) return@forEach
        if (points.size == 1) {
            canvas.drawCircle(points.first().x * source.width, points.first().y * source.height, paint.strokeWidth / 2f, paint.apply { style = Paint.Style.FILL })
            paint.style = Paint.Style.STROKE
        } else {
            val path = Path().apply {
                moveTo(points.first().x * source.width, points.first().y * source.height)
                points.drop(1).forEach { lineTo(it.x * source.width, it.y * source.height) }
            }
            canvas.drawPath(path, paint)
        }
    }
    paint.style = Paint.Style.FILL
    textRegions.forEach { rect ->
        canvas.drawRect(RectF(rect.left * source.width, rect.top * source.height, rect.right * source.width, rect.bottom * source.height), paint)
    }
    return mask
}


/**
 * Returns the smallest power-of-two decode sample that keeps the longest edge within the limit.
 * BitmapFactory expects power-of-two values; integer division by 4096 can otherwise leave very
 * large source images almost or completely un-downsampled.
 */
internal fun aiEraseSampleSize(width: Int, height: Int, maxDimension: Int = 4_096): Int {
    require(width > 0 && height > 0) { "The source image dimensions are invalid." }
    require(maxDimension > 0) { "The maximum decoded image dimension must be positive." }
    var sampleSize = 1
    fun sampledDimension(value: Int): Int =
        ((value.toLong() + sampleSize - 1L) / sampleSize).toInt()
    while (max(sampledDimension(width), sampledDimension(height)) > maxDimension) {
        sampleSize *= 2
    }
    return sampleSize
}
