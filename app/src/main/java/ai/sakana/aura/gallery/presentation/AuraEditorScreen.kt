package ai.sakana.aura.gallery.presentation

import android.content.ClipData
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import ai.sakana.aura.gallery.BuildConfig
import ai.sakana.aura.gallery.diagnostics.DiagnosticReportExporter
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.AuraToneColorMatrix
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.data.local.EditHistoryEntity
import ai.sakana.aura.gallery.domain.editing.EditParams
import ai.sakana.aura.gallery.domain.editing.EditorCropRules
import ai.sakana.aura.gallery.ui.edit.EditHistoryPanel
import ai.sakana.aura.gallery.domain.recognition.AiSet
import ai.sakana.aura.gallery.domain.recognition.AiSetRules
import ai.sakana.aura.gallery.domain.recognition.DetectedFace
import ai.sakana.aura.gallery.domain.recognition.PersonCluster
import ai.sakana.aura.gallery.domain.recognition.SceneCluster
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import ai.sakana.aura.gallery.platform.MediaPermissionPolicy
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import timber.log.Timber

@Composable
internal fun AuraEditorScreen(
    item: MediaItem,
    editHistory: List<EditHistoryEntity>?,
    isExporting: Boolean,
    onBack: () -> Unit,
    onSavePreset: (String, EditParams) -> Unit,
    onApplyPreset: (EditHistoryEntity) -> Unit,
    onBranchPreset: (EditHistoryEntity, String) -> Unit,
    onDeletePreset: (EditHistoryEntity) -> Unit,
    onResetHistory: () -> Unit,
    onSaveCopy: (ColorMatrix, EditParams, Int, Float?) -> Unit,
    onStartAiErase: (String) -> Unit,
) {
    var brightness by remember(item.contentUri) { mutableFloatStateOf(0f) }
    var contrast by remember(item.contentUri) { mutableFloatStateOf(0f) }
    var saturation by remember(item.contentUri) { mutableFloatStateOf(0f) }
    var warmth by remember(item.contentUri) { mutableFloatStateOf(0f) }
    var restoredHistory by remember(item.contentUri) { mutableStateOf(false) }
    var compareOriginal by remember { mutableStateOf(false) }
    var showAiEditInfo by remember { mutableStateOf(false) }
    var editorMode by remember { mutableStateOf(EditorMode.ADJUST) }
    var rotationDegrees by remember(item.contentUri) { mutableIntStateOf(0) }
    var cropAspectRatio by remember(item.contentUri) { mutableStateOf<Float?>(null) }
    var selectedAiTool by remember { mutableStateOf("") }
    val context = LocalContext.current
    val params = remember(brightness, contrast, saturation, warmth) {
        EditParams(brightness, contrast, saturation, warmth)
    }
    LaunchedEffect(item.contentUri, editHistory) {
        val history = editHistory ?: return@LaunchedEffect
        if (!restoredHistory) {
            history.firstOrNull(EditHistoryEntity::isActive)?.let { active ->
                brightness = active.brightness
                contrast = active.contrast
                saturation = active.saturation
                warmth = active.warmth
            }
            restoredHistory = true
        }
    }
    val matrix = remember(brightness, contrast, saturation, warmth) {
        AuraToneColorMatrix.create(brightness, contrast, saturation, warmth)
    }
    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to library", tint = AuraTokens.Paper) }
            Column(Modifier.weight(1f)) {
                Text(item.displayName ?: "Photo", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    item.width.toString() + " × " + item.height + " · " + Formatter.formatShortFileSize(context, item.sizeBytes),
                    color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 10.sp,
                )
            }
        }
        Box(Modifier.fillMaxWidth().weight(0.58f).background(Color.Black)) {
            AsyncImage(
                model = item.contentUri.toUri(),
                contentDescription = "Photo preview",
                modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = if (compareOriginal) 0f else rotationDegrees.toFloat() },
                contentScale = if (cropAspectRatio == null) ContentScale.Fit else ContentScale.Crop,
                colorFilter = if (compareOriginal) null else ColorFilter.colorMatrix(matrix),
            )
            Text(
                if (compareOriginal) "ORIGINAL" else "PREVIEW",
                Modifier.align(Alignment.TopStart).padding(16.dp)
                    .background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
                color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 10.sp, letterSpacing = 1.sp,
            )
        }
        Column(
            Modifier.fillMaxWidth().weight(0.42f).background(AuraTokens.Surface1)
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(3.dp).background(AuraTokens.HairlineStrong, CircleShape))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EditorMode.values().forEach { mode ->
                    Box(Modifier.weight(1f)) {
                        HairlineButton(
                            text = if (editorMode == mode) "✓ ${mode.label}" else mode.label,
                            onClick = { editorMode = mode },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = true,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            when (editorMode) {
                EditorMode.ADJUST -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Tone and light", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("ORIGINAL PRESERVED", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 0.4.sp)
                    }
                    ToneSlider("Brightness", brightness) { b