package ai.sakana.aura.gallery.presentation

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.editing.AiEraseRequestRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

@Composable
internal fun AiEraseScreen(
    item: MediaItem,
    modelReady: Boolean,
    viewModel: AiEraseViewModel,
    requestPrompt: String,
    onBack: () -> Unit,
    onDownloadModel: () -> Unit,
) {
    val context = LocalContext.current
    val autoDetectText = remember(item.contentUri, requestPrompt) {
        AiEraseRequestRules.shouldAutoDetectText(requestPrompt)
    }
    val eraseState by viewModel.state.collectAsState()
    var bitmap by remember(item.contentUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(item.contentUri) { mutableStateOf<String?>(null) }
    var isDetectingText by remember { mutableStateOf(false) }
    var strokes by remember { mutableStateOf<List<List<androidx.compose.ui.geometry.Offset>>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<List<androidx.compose.ui.geometry.Offset>>(emptyList()) }
    var textRegions by remember { mutableStateOf<List<NormalizedTextRect>>(emptyList()) }
    var automaticTextDetectionStarted by remember(item.contentUri) { mutableStateOf(false) }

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
                val orientation = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                    ?: ExifInterface.ORIENTATION_NORMAL
                val rotation = when (orientation) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
                if (rotation != 0f) {
                    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(rotation) }, true)
                    if (rotated !== decoded) decoded.recycle()
                    decoded = rotated
                }
                decoded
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

    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = AuraTokens.Paper) }
            Column(Modifier.weight(1f)) {
                Text("AI Erase", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 23.sp)
                Text("ON-DEVICE INPAINTING", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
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
                    Text("Paint over an object, text or watermark. Aura fills only the highlighted region.", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp, modifier = Modifier.padding(vertical = 5.dp))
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
                        Canvas(
                            Modifier.fillMaxSize().pointerInput(source) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        activeStroke = listOf(androidx.compose.ui.geometry.Offset(start.x / size.width, start.y / size.height))
                     