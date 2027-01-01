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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalDensity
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
import ai.sakana.aura.gallery.design.AuraInteractionTokens
import ai.sakana.aura.gallery.design.AuraToneColorMatrix
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.agent.AgentEditorModelAction
import ai.sakana.aura.gallery.domain.agent.AgentEditorModelActionPolicy
import ai.sakana.aura.gallery.data.local.EditHistoryEntity
import ai.sakana.aura.gallery.domain.editing.EditParams
import ai.sakana.aura.gallery.domain.editing.EditorCropRules
import ai.sakana.aura.gallery.domain.editing.FreeformCropHandle
import ai.sakana.aura.gallery.domain.editing.NormalizedCropRect
import ai.sakana.aura.gallery.domain.editing.EditorCropPreviewRules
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
    onSaveCopy: (ColorMatrix, EditParams, Int, Float?, NormalizedCropRect?) -> Unit,
    agentState: LocalAgentUiState,
    onAgentSendMessage: (String) -> Unit,
    onAgentStopResponse: () -> Unit,
    onDownloadAgentModel: () -> Unit,
    onLoadAgentModel: () -> Unit,
    onApproveAgentActions: () -> Unit,
    onDismissAgentActions: () -> Unit,
    onStartAiErase: (String) -> Unit,
) {
    var brightness by rememberSaveable(item.contentUri) { mutableFloatStateOf(0f) }
    var contrast by rememberSaveable(item.contentUri) { mutableFloatStateOf(0f) }
    var saturation by rememberSaveable(item.contentUri) { mutableFloatStateOf(0f) }
    var warmth by rememberSaveable(item.contentUri) { mutableFloatStateOf(0f) }
    var restoredHistory by rememberSaveable(item.contentUri) { mutableStateOf(false) }
    var compareOriginal by remember { mutableStateOf(false) }
    var showAiEditInfo by remember { mutableStateOf(false) }
    var editorMode by rememberSaveable(item.contentUri) { mutableStateOf(EditorMode.ADJUST) }
    var showAgentChat by rememberSaveable(item.contentUri) { mutableStateOf(false) }
    var agentChatMinimized by rememberSaveable(item.contentUri) { mutableStateOf(false) }
    var agentChatOffsetX by rememberSaveable(item.contentUri) { mutableFloatStateOf(0f) }
    var agentChatOffsetY by rememberSaveable(item.contentUri) { mutableFloatStateOf(0f) }
    var rotationDegrees by rememberSaveable(item.contentUri) { mutableIntStateOf(0) }
    var cropAspectRatio by rememberSaveable(item.contentUri) { mutableStateOf<Float?>(null) }
    var freeformCropEnabled by rememberSaveable(item.contentUri) { mutableStateOf(false) }
    var freeformLeft by rememberSaveable(item.contentUri) { mutableFloatStateOf(0.08f) }
    var freeformTop by rememberSaveable(item.contentUri) { mutableFloatStateOf(0.08f) }
    var freeformRight by rememberSaveable(item.contentUri) { mutableFloatStateOf(0.92f) }
    var freeformBottom by rememberSaveable(item.contentUri) { mutableFloatStateOf(0.92f) }
    val freeformCropRect = remember(freeformLeft, freeformTop, freeformRight, freeformBottom) {
        NormalizedCropRect(freeformLeft, freeformTop, freeformRight, freeformBottom)
    }
    val rotatedCropSourceSize = remember(item.width, item.height, rotationDegrees) {
        EditorCropPreviewRules.rotatedSourceSize(item.width, item.height, rotationDegrees)
    }
    fun updateCropSelection(rect: NormalizedCropRect) {
        freeformLeft = rect.left
        freeformTop = rect.top
        freeformRight = rect.right
        freeformBottom = rect.bottom
    }
    fun rotateCrop(clockwise: Boolean) {
        val nextRotation = EditorCropRules.normalizeRotation(rotationDegrees + if (clockwise) 90 else -90)
        rotationDegrees = nextRotation
        if (freeformCropEnabled) {
            val rotatedSelection = if (clockwise) {
                NormalizedCropRect(
                    left = 1f - freeformCropRect.bottom,
                    top = freeformCropRect.left,
                    right = 1f - freeformCropRect.top,
                    bottom = freeformCropRect.right,
                )
            } else {
                NormalizedCropRect(
                    left = freeformCropRect.top,
                    top = 1f - freeformCropRect.right,
                    right = freeformCropRect.bottom,
                    bottom = 1f - freeformCropRect.left,
                )
            }
            updateCropSelection(rotatedSelection)
        } else {
            cropAspectRatio?.let { ratio ->
                EditorCropPreviewRules.rotatedSourceSize(item.width, item.height, nextRotation)?.let { size ->
                    EditorCropRules.centerCropNormalized(size.width, size.height, ratio)?.let(::updateCropSelection)
                }
            }
        }
    }
    var selectedAiTool by rememberSaveable(item.contentUri) { mutableStateOf("") }
    var activeToneTool by rememberSaveable(item.contentUri) { mutableStateOf(ToneTool.BRIGHTNESS) }
    var showPresetsPanel by rememberSaveable(item.contentUri) { mutableStateOf(false) }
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
    LaunchedEffect(item.contentUri) {
        // Migrate an old saved CHAT tab state without shrinking the editor workspace.
        if (editorMode == EditorMode.CHAT) {
            editorMode = EditorMode.ADJUST
            showAgentChat = true
        }
    }
    BackHandler(enabled = showAgentChat) {
        if (agentChatMinimized) showAgentChat = false else agentChatMinimized = true
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        val density = LocalDensity.current.density
        val agentChatWidth = minOf(maxWidth * 0.92f, 420.dp)
        // Keep Aura Chat compact enough that it does not cover the image preview.
        val agentChatHeight = maxHeight * 0.50f
        val chatDragWidth = maxWidth
        val chatDragHeight = maxHeight
        LaunchedEffect(maxWidth, maxHeight) {
            agentChatOffsetX = agentChatOffsetX.coerceIn(
                -(agentChatWidth.value - 72f).coerceAtLeast(0f),
                12f,
            )
            agentChatOffsetY = agentChatOffsetY.coerceIn(
                -(agentChatHeight.value - 72f).coerceAtLeast(0f),
                12f,
            )
        }
        Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding()
                .heightIn(min = 42.dp)
                .padding(start = 4.dp, end = 12.dp, top = 1.dp, bottom = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to library", tint = AuraTokens.Paper) }
            Text(
                item.displayName ?: "Photo",
                modifier = Modifier.weight(1f),
                color = AuraTokens.Paper,
                fontFamily = Manrope,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.width.toString() + " × " + item.height + " · " + Formatter.formatShortFileSize(context, item.sizeBytes),
                color = AuraTokens.PaperFaint,
                fontFamily = JetBrainsMono,
                fontSize = 9.sp,
                maxLines = 1,
            )
        }
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth()
                .weight(0.65f)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            // Fit the post-rotation image bounds into the viewport. The child is measured
            // in source orientation, then rotated around its center to these exact bounds.
            val isQuarterTurn = !compareOriginal &&
                EditorCropRules.normalizeRotation(rotationDegrees) in setOf(90, 270)
            val imageAspectRatio = if (isQuarterTurn) {
                item.height.coerceAtLeast(1).toFloat() / item.width.coerceAtLeast(1)
            } else {
                item.width.coerceAtLeast(1).toFloat() / item.height.coerceAtLeast(1)
            }
            val viewportAspectRatio = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
            val fitToHeight = viewportAspectRatio > imageAspectRatio
            val previewWidth = if (fitToHeight) maxHeight * imageAspectRatio else maxWidth
            val previewHeight = if (fitToHeight) maxHeight else maxWidth / imageAspectRatio
            val sourceLayoutWidth = if (isQuarterTurn) previewHeight else previewWidth
            val sourceLayoutHeight = if (isQuarterTurn) previewWidth else previewHeight

            AsyncImage(
                model = item.contentUri.toUri(),
                contentDescription = "Photo preview",
                modifier = Modifier.width(sourceLayoutWidth).height(sourceLayoutHeight)
                    .graphicsLayer { rotationZ = if (compareOriginal) 0f else rotationDegrees.toFloat() },
                contentScale = ContentScale.Fit,
                colorFilter = if (compareOriginal) null else ColorFilter.colorMatrix(matrix),
            )
            if (
                editorMode == EditorMode.CROP &&
                !compareOriginal &&
                rotatedCropSourceSize != null &&
                (freeformCropEnabled || cropAspectRatio != null)
            ) {
                FreeformCropPreviewOverlay(
                    sourceWidth = rotatedCropSourceSize.width,
                    sourceHeight = rotatedCropSourceSize.height,
                    selection = freeformCropRect,
                    lockedAspectRatio = cropAspectRatio.takeUnless { freeformCropEnabled },
                    onSelectionChange = ::updateCropSelection,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Text(
                if (compareOriginal) "ORIGINAL" else "PREVIEW",
                Modifier.align(Alignment.TopStart).padding(16.dp)
                    .background(AuraTokens.GlassHigh, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
                color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 10.sp, letterSpacing = 1.sp,
            )
        }
        Column(
            Modifier.fillMaxWidth()
                .weight(0.35f)
                // Keep the editor controls and save actions above Android's system
                // navigation area. The root Void background remains visible below.
                .navigationBarsPadding()
                .background(AuraTokens.Surface1)
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(3.dp).background(AuraTokens.HairlineStrong, CircleShape))
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EditorMode.values().forEach { mode ->
                    val isSelected = if (mode == EditorMode.CHAT) showAgentChat else editorMode == mode
                    Box(
                        Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) AuraTokens.AngelicVeilMid else AuraTokens.AngelicVeilLow)
                            .border(1.dp, if (isSelected) AuraTokens.HairlineStrong else AuraTokens.Hairline, RoundedCornerShape(10.dp))
                            .clickable {
                                if (mode == EditorMode.CHAT) {
                                    showAgentChat = true
                                    agentChatMinimized = false
                                } else {
                                    editorMode = mode
                                }
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            mode.label,
                            color = if (isSelected) AuraTokens.Paper else AuraTokens.PaperMuted,
                            fontFamily = Manrope,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                    when (editorMode) {
                        EditorMode.ADJUST -> {
                            val activeValue = when (activeToneTool) {
                                ToneTool.BRIGHTNESS -> brightness
                                ToneTool.CONTRAST -> contrast
                                ToneTool.SATURATION -> saturation
                                ToneTool.WARMTH -> warmth
                            }
                            val setActiveValue: (Float) -> Unit = { value ->
                                when (activeToneTool) {
                                    ToneTool.BRIGHTNESS -> brightness = value
                                    ToneTool.CONTRAST -> contrast = value
                                    ToneTool.SATURATION -> saturation = value
                                    ToneTool.WARMTH -> warmth = value
                                }
                            }
                            if (!showPresetsPanel) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(activeToneTool.label, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (kotlin.math.abs(activeValue) > 0.005f) {
                                            Text(
                                                "RESET",
                                                color = AuraTokens.Safelight,
                                                fontFamily = JetBrainsMono,
                                                fontSize = 10.sp,
                                                modifier = Modifier.clickable { setActiveValue(0f) },
                                            )
                                        }
                                        Text("ORIGINAL PRESERVED", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 0.4.sp)
                                    }
                                }
                                ToneSlider(activeToneTool.label, activeValue, setActiveValue)
                            }
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ToneTool.values().forEach { tool ->
                                    val toolValue = when (tool) {
                                        ToneTool.BRIGHTNESS -> brightness
                                        ToneTool.CONTRAST -> contrast
                                        ToneTool.SATURATION -> saturation
                                        ToneTool.WARMTH -> warmth
                                    }
                                    EditorDrawerChip(
                                        label = tool.label,
                                        badge = if (kotlin.math.abs(toolValue) > 0.005f) {
                                            (if (toolValue > 0f) "+" else "") + String.format(Locale.US, "%.2f", toolValue)
                                        } else null,
                                        icon = tool.icon,
                                        selected = !showPresetsPanel && activeToneTool == tool,
                                        onClick = {
                                            showPresetsPanel = false
                                            activeToneTool = tool
                                        },
                                    )
                                }
                                EditorDrawerChip(
                                    label = "Presets",
                                    badge = editHistory?.size?.takeIf { it > 0 }?.toString(),
                                    icon = Icons.Outlined.Tune,
                                    selected = showPresetsPanel,
                                    onClick = { showPresetsPanel = !showPresetsPanel },
                                )
                            }
                        }
                        EditorMode.CROP -> {
                            Text("Rotate and crop", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                "Choose a ratio, then drag inside the frame to reposition it. Drag an edge or corner to resize; ratio presets stay locked to their selected shape.",
                                color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Original" to null, "1:1" to 1f, "4:3" to (4f / 3f), "16:9" to (16f / 9f)).forEach { (label, ratio) ->
                                    Box(Modifier.weight(1f)) {
                                        HairlineButton(
                                            text = if (!freeformCropEnabled && cropAspectRatio == ratio) "✓ $label" else label,
                                            onClick = {
                                                if (ratio == null) {
                                                    freeformCropEnabled = false
                                                    cropAspectRatio = null
                                                } else {
                                                    rotatedCropSourceSize?.let { sourceSize ->
                                                        EditorCropRules.centerCropNormalized(
                                                            sourceSize.width,
                                                            sourceSize.height,
                                                            ratio,
                                                        )?.let(::updateCropSelection)
                                                        freeformCropEnabled = false
                                                        cropAspectRatio = ratio
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                            HairlineButton(
                                if (freeformCropEnabled) "✓ FREEFORM" else "FREEFORM CROP",
                                {
                                    freeformCropEnabled = true
                                    cropAspectRatio = null
                                },
                                Modifier.fillMaxWidth(),
                            )
                            Text(
                                if (freeformCropEnabled) {
                                    "Freeform: drag inside the crop to move it; drag any of the 8 handles to resize."
                                } else if (cropAspectRatio != null) {
                                    "Ratio locked: move the crop freely; resize from any edge or corner without changing the selected ratio."
                                } else {
                                    "Original frame selected. Choose a ratio or switch to freeform crop."
                                },
                                color = AuraTokens.PaperFaint,
                                fontFamily = Manrope,
                                fontSize = 9.sp,
                                lineHeight = 13.sp,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Box(Modifier.weight(1f)) {
                                    HairlineButton("↶ Rotate left", { rotateCrop(clockwise = false) }, Modifier.fillMaxWidth())
                                }
                                Box(Modifier.weight(1f)) {
                                    HairlineButton("Rotate right ↷", { rotateCrop(clockwise = true) }, Modifier.fillMaxWidth())
                                }
                            }
                            Text(
                                "${rotationDegrees}° rotation · ${if (freeformCropEnabled) "freeform selection" else cropAspectRatio?.let { String.format(Locale.US, "%.2f:1", it) } ?: "original frame"}",
                                color = AuraTokens.PaperFaint,
                                fontFamily = JetBrainsMono,
                                fontSize = 9.sp,
                            )
                        }
                        EditorMode.AI -> {
                            Text("AI object tools", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("Paint over an object, text or watermark with the eraser brush. Aura fills the reviewed mask and saves a separate copy; your original stays unchanged.", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 11.sp, lineHeight = 16.sp)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.weight(1f)) {
                                    HairlineButton("Erase with brush", { onStartAiErase("Remove the selected object from this photo.") }, Modifier.fillMaxWidth())
                                }
                                Box(Modifier.weight(1f)) {
                                    HairlineButton("Remove text", { onStartAiErase("Remove text or a watermark from this photo.") }, Modifier.fillMaxWidth())
                                }
                            }
                            Text("Brush mask · on-device LaMa or Colab GPU · original preserved", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp, lineHeight = 12.sp)
                            HairlineButton("Extend image", { selectedAiTool = "Extend image"; showAiEditInfo = true }, Modifier.fillMaxWidth())
                        }
                        EditorMode.CHAT -> Unit
                    }
                    if (editorMode != EditorMode.ADJUST || showPresetsPanel) {
                        Spacer(Modifier.height(8.dp))
                        EditHistoryPanel(
                        presets = editHistory.orEmpty(),
                        onSaveCurrent = { name -> onSavePreset(name, params) },
                        onApply = { preset ->
                            brightness = preset.brightness
                            contrast = preset.contrast
                            saturation = preset.saturation
                            warmth = preset.warmth
                            onApplyPreset(preset)
                        },
                        onBranch = onBranchPreset,
                        onDelete = onDeletePreset,
                        onReset = {
                            brightness = 0f
                            contrast = 0f
                            saturation = 0f
                            warmth = 0f
                            onResetHistory()
                        },
                        )
                    }
                }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).navigationBarsPadding(),
            ) {
                Box(Modifier.weight(1f)) {
                    HoldCompareButton("Hold to compare", { compareOriginal = true }, { compareOriginal = false })
                }
                Box(Modifier.weight(1f)) {
                    HairlineButton(
                        if (isExporting) "Saving version…" else "Save as latest version",
                        { onSaveCopy(matrix, params, rotationDegrees, null, freeformCropRect.takeIf { freeformCropEnabled || cropAspectRatio != null }) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isExporting,
                    )
                }
            }
        }

        }
        if (showAgentChat) {
            if (agentChatMinimized) {
                Row(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 18.dp)
                        .offset(x = agentChatOffsetX.dp, y = agentChatOffsetY.dp)
                        .navigationBarsPadding(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        onClick = { showAgentChat = false },
                        shape = CircleShape,
                        color = AuraTokens.Surface2,
                        border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.Hairline),
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "Close Aura Agent",
                            tint = AuraTokens.PaperMuted,
                            modifier = Modifier.padding(10.dp).size(16.dp),
                        )
                    }
                    Surface(
                        onClick = { agentChatMinimized = false },
                        shape = CircleShape,
                        color = AuraTokens.Safelight,
                        shadowElevation = 10.dp,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AuraTokens.Void)
                            Text("Aura Agent", color = AuraTokens.Void, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .offset(x = agentChatOffsetX.dp, y = agentChatOffsetY.dp)
                        .width(agentChatWidth)
                        .height(agentChatHeight)
                        .navigationBarsPadding()
                        .imePadding(),
                    shape = RoundedCornerShape(20.dp),
                    color = AuraTokens.Surface1,
                    border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.HairlineStrong),
                    shadowElevation = 18.dp,
                ) {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth()
                                .pointerInput(chatDragWidth, chatDragHeight) {
                                    detectDragGestures { change, dragAmount ->
                                        val minX = -(agentChatWidth.value - 72f).coerceAtLeast(0f)
                                        val minY = -(agentChatHeight.value - 72f).coerceAtLeast(0f)
                                        agentChatOffsetX = (agentChatOffsetX + dragAmount.x / density).coerceIn(minX, 12f)
                                        agentChatOffsetY = (agentChatOffsetY + dragAmount.y / density).coerceIn(minY, 12f)
                                        change.consume()
                                    }
                                }
                                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(15.dp))
                                    Text("AURA AGENT", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    item.displayName ?: "Current photo",
                                    color = AuraTokens.PaperFaint,
                                    fontFamily = Manrope,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { agentChatMinimized = true }, modifier = Modifier.size(AuraInteractionTokens.MinimumTouchTarget)) {
                                Icon(Icons.Outlined.ExpandMore, contentDescription = "Minimize Aura Agent", tint = AuraTokens.PaperMuted)
                            }
                            IconButton(onClick = { showAgentChat = false }, modifier = Modifier.size(AuraInteractionTokens.MinimumTouchTarget)) {
                                Icon(Icons.Outlined.Close, contentDescription = "Close Aura Agent", tint = AuraTokens.PaperMuted)
                            }
                        }
                        HorizontalDivider(color = AuraTokens.Hairline)
                        EditorAuraChatPanel(
                            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            item = item,
                            state = agentState,
                            onSendMessage = onAgentSendMessage,
                            onStopResponse = onAgentStopResponse,
                            onDownloadTextModel = onDownloadAgentModel,
                            onLoadTextModel = onLoadAgentModel,
                            onApproveActions = onApproveAgentActions,
                            onDismissActions = onDismissAgentActions,
                        )
                    }
                }
            }
        }
    }
    if (showAiEditInfo) {
        AlertDialog(
            onDismissRequest = { showAiEditInfo = false },
            title = { Text("${selectedAiTool.ifBlank { "AI Edit" }} is not available offline") },
            text = { Text("The installed LaMa model fills a user-selected region inside an existing photo. Extending the canvas requires a separate generative image model, which is not included in this build. No image has been changed.") },
            confirmButton = { TextButton(onClick = { showAiEditInfo = false }) { Text("OK") } },
        )
    }
}

@Composable
private fun FreeformCropPreviewOverlay(
    sourceWidth: Int,
    sourceHeight: Int,
    selection: NormalizedCropRect,
    onSelectionChange: (NormalizedCropRect) -> Unit,
    modifier: Modifier = Modifier,
    lockedAspectRatio: Float? = null,
) {
    // Keep the pointer coroutine alive while selection state changes during a drag.
    // A changing pointerInput key would cancel the active gesture on every crop update.
    val latestSelection = rememberUpdatedState(selection)
    val latestOnSelectionChange = rememberUpdatedState(onSelectionChange)
    val latestLockedAspectRatio = rememberUpdatedState(lockedAspectRatio)

    Canvas(
        modifier.pointerInput(sourceWidth, sourceHeight) {
            // 0..7 are clockwise resize handles; 8 moves the complete crop rectangle.
            var activeHandle = -1
            detectDragGestures(
                onDragStart = { position ->
                    val image = EditorCropPreviewRules.imageFrame(
                        size.width.toFloat(),
                        size.height.toFloat(),
                        sourceWidth,
                        sourceHeight,
                    )
                    val current = latestSelection.value
                    if (image == null) {
                        activeHandle = -1
                    } else {
                        val imageWidth = image.right - image.left
                        val imageHeight = image.bottom - image.top
                        val left = image.left + current.left * imageWidth
                        val top = image.top + current.top * imageHeight
                        val right = image.left + current.right * imageWidth
                        val bottom = image.top + current.bottom * imageHeight
                        val middleX = (left + right) / 2f
                        val middleY = (top + bottom) / 2f
                        val handles = listOf(
                            Offset(left, top),
                            Offset(middleX, top),
                            Offset(right, top),
                            Offset(right, middleY),
                            Offset(right, bottom),
                            Offset(middleX, bottom),
                            Offset(left, bottom),
                            Offset(left, middleY),
                        )
                        val handleRadius = 30.dp.toPx()
                        val nearest = handles.indices.minByOrNull { index ->
                            (handles[index] - position).getDistance()
                        }
                        activeHandle = if (
                            nearest != null &&
                            (handles[nearest] - position).getDistance() <= handleRadius
                        ) {
                            nearest
                        } else if (
                            position.x in left..right &&
                            position.y in top..bottom
                        ) {
                            8
                        } else {
                            -1
                        }
                    }
                },
                onDrag = { change, dragAmount ->
                    if (activeHandle !in 0..8) return@detectDragGestures
                    val image = EditorCropPreviewRules.imageFrame(
                        size.width.toFloat(),
                        size.height.toFloat(),
                        sourceWidth,
                        sourceHeight,
                    ) ?: return@detectDragGestures
                    val current = latestSelection.value.clamped() ?: return@detectDragGestures
                    val imageWidth = (image.right - image.left).coerceAtLeast(1f)
                    val imageHeight = (image.bottom - image.top).coerceAtLeast(1f)
                    val x = ((change.position.x - image.left) / imageWidth).coerceIn(0f, 1f)
                    val y = ((change.position.y - image.top) / imageHeight).coerceIn(0f, 1f)
                    val next = if (activeHandle == 8) {
                        EditorCropRules.moveFreeformCrop(
                            current,
                            dragAmount.x / imageWidth,
                            dragAmount.y / imageHeight,
                        )
                    } else if (latestLockedAspectRatio.value != null) {
                        EditorCropRules.resizeFreeformCropWithAspect(
                            current,
                            FreeformCropHandle.entries[activeHandle],
                            x,
                            y,
                            sourceWidth,
                            sourceHeight,
                            latestLockedAspectRatio.value!!,
                        )
                    } else {
                        EditorCropRules.resizeFreeformCrop(
                            current,
                            FreeformCropHandle.entries[activeHandle],
                            x,
                            y,
                        )
                    }

                    if (next != null && next != current) {
                        change.consume()
                        latestOnSelectionChange.value(next)
                    }
                },
                onDragEnd = { activeHandle = -1 },
                onDragCancel = { activeHandle = -1 },
            )
        },
    ) {
        val image = EditorCropPreviewRules.imageFrame(
            size.width.toFloat(),
            size.height.toFloat(),
            sourceWidth,
            sourceHeight,
        ) ?: return@Canvas
        val width = image.right - image.left
        val height = image.bottom - image.top
        val left = image.left + selection.left * width
        val top = image.top + selection.top * height
        val right = image.left + selection.right * width
        val bottom = image.top + selection.bottom * height
        val middleX = (left + right) / 2f
        val middleY = (top + bottom) / 2f
        val shade = Color.Black.copy(alpha = 0.62f)

        drawRect(shade, topLeft = Offset(image.left, image.top), size = androidx.compose.ui.geometry.Size(width, (top - image.top).coerceAtLeast(0f)))
        drawRect(shade, topLeft = Offset(image.left, bottom), size = androidx.compose.ui.geometry.Size(width, (image.bottom - bottom).coerceAtLeast(0f)))
        drawRect(shade, topLeft = Offset(image.left, top), size = androidx.compose.ui.geometry.Size((left - image.left).coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)))
        drawRect(shade, topLeft = Offset(right, top), size = androidx.compose.ui.geometry.Size((image.right - right).coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)))
        drawRect(
            Color.White,
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
            style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()),
        )

        val handles = listOf(
            Offset(left, top),
            Offset(middleX, top),
            Offset(right, top),
            Offset(right, middleY),
            Offset(right, bottom),
            Offset(middleX, bottom),
            Offset(left, bottom),
            Offset(left, middleY),
        )
        handles.forEachIndexed { index, point ->
            val radius = if (index % 2 == 0) 7.dp.toPx() else 5.dp.toPx()
            drawCircle(Color.White, radius, point)
            drawCircle(Color.Black, radius, point, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
    }
}

@Composable
private fun CropPreviewOverlay(
    sourceWidth: Int,
    sourceHeight: Int,
    targetAspectRatio: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val frame = EditorCropPreviewRules.frame(
            containerWidth = size.width,
            containerHeight = size.height,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            targetAspectRatio = targetAspectRatio,
        ) ?: return@Canvas
        val shade = Color.Black.copy(alpha = 0.62f)
        val frameWidth = frame.right - frame.left
        val frameHeight = frame.bottom - frame.top
        drawRect(shade, size = androidx.compose.ui.geometry.Size(size.width, frame.top))
        drawRect(
            shade,
            topLeft = Offset(0f, frame.bottom),
            size = androidx.compose.ui.geometry.Size(size.width, (size.height - frame.bottom).coerceAtLeast(0f)),
        )
        drawRect(
            shade,
            topLeft = Offset(0f, frame.top),
            size = androidx.compose.ui.geometry.Size(frame.left, frameHeight),
        )
        drawRect(
            shade,
            topLeft = Offset(frame.right, frame.top),
            size = androidx.compose.ui.geometry.Size((size.width - frame.right).coerceAtLeast(0f), frameHeight),
        )
        val stroke = 2.dp.toPx()
        drawRect(
            color = Color.White,
            topLeft = Offset(frame.left, frame.top),
            size = androidx.compose.ui.geometry.Size(frameWidth, frameHeight),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
        )
        // Thirds guides make it clear that this frame—not the whole viewport—is being saved.
        for (fraction in listOf(1f / 3f, 2f / 3f)) {
            val x = frame.left + frameWidth * fraction
            val y = frame.top + frameHeight * fraction
            drawLine(Color.White.copy(alpha = 0.55f), Offset(x, frame.top), Offset(x, frame.bottom), strokeWidth = 1.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.55f), Offset(frame.left, y), Offset(frame.right, y), strokeWidth = 1.dp.toPx())
        }
    }
}

@Composable
private fun EditorAuraChatPanel(
    modifier: Modifier,
    item: MediaItem,
    state: LocalAgentUiState,
    onSendMessage: (String) -> Unit,
    onStopResponse: () -> Unit,
    onDownloadTextModel: () -> Unit,
    onLoadTextModel: () -> Unit,
    onApproveActions: () -> Unit,
    onDismissActions: () -> Unit,
) {
    var draft by rememberSaveable(item.contentUri) { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.lastOrNull()?.id, state.streamingMessage, state.isThinking, state.modelError) {
        val extraRows = if (!state.streamingMessage.isNullOrBlank() || state.isThinking) 1 else 0
        val errorRows = if (state.modelError.isNullOrBlank()) 0 else 1
        val lastItem = state.messages.size + extraRows + errorRows - 1
        if (lastItem >= 0) listState.animateScrollToItem(lastItem)
    }
    Column(modifier) {
        Text(
            "PHOTO OPEN: ${item.displayName ?: "Untitled"} · ${item.width} × ${item.height}",
            color = AuraTokens.PaperFaint,
            fontFamily = JetBrainsMono,
            fontSize = 8.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!state.isModelReady) {
            val editorModelAction = AgentEditorModelActionPolicy.resolve(
                status = state.llmDownload.status,
                isReady = state.isModelReady,
                isLoading = state.isLoadingModel,
                isCustomModel = state.selectedModelIsCustom,
            )
            val isDownloading = state.llmDownload.status in setOf("Queued", "Downloading")
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    when {
                        state.isLoadingModel -> "Loading Aura's local chat model…"
                        isDownloading -> "Downloading Aura's local chat model…"
                        editorModelAction == AgentEditorModelAction.LOAD -> "The local chat model is downloaded and ready to load."
                        editorModelAction == AgentEditorModelAction.RETRY -> "The local chat model download failed."
                        state.llmDownload.status == "Unsupported" -> "This device cannot load the selected local chat model."
                        else -> "Download the local chat model to start."
                    },
                    color = AuraTokens.PaperMuted,
                    fontFamily = Manrope,
                    fontSize = 9.sp,
                    modifier = Modifier.weight(1f),
                )
                when (editorModelAction) {
                    AgentEditorModelAction.LOAD -> TextButton(onClick = onLoadTextModel) {
                        Text("LOAD", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                    AgentEditorModelAction.DOWNLOAD,
                    AgentEditorModelAction.RETRY -> TextButton(onClick = onDownloadTextModel) {
                        Text(
                            if (editorModelAction == AgentEditorModelAction.RETRY) "RETRY" else "DOWNLOAD",
                            color = AuraTokens.Safelight,
                            fontFamily = JetBrainsMono,
                            fontSize = 8.sp,
                        )
                    }
                    AgentEditorModelAction.NONE -> Unit
                }
            }
            if (state.isLoadingModel || isDownloading) {
                LinearProgressIndicator(
                    progress = { state.llmDownload.progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = AuraTokens.Safelight,
                    trackColor = AuraTokens.Surface3,
                )
            }
            state.llmDownload.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, fontSize = 9.sp)
            }
        }
        if (state.pendingActions.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                color = AuraTokens.Surface2,
                shape = RoundedCornerShape(10.dp),
            ) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("AURA ACTIONS NEED APPROVAL · ${state.pendingActions.size}", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    Text(state.pendingActions.first().originalUserPrompt, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onApproveActions,
                            enabled = !state.isProcessingPendingActions,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                        ) { Text("APPROVE", fontSize = 9.sp) }
                        TextButton(onClick = onDismissActions, enabled = !state.isProcessingPendingActions) {
                            Text("DISCARD", color = AuraTokens.PaperMuted, fontSize = 9.sp)
                        }
                    }
                }
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            items(items = state.messages, key = { message -> message.id }) { message ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
                ) {
                    Surface(
                        modifier = Modifier.widthIn(max = 420.dp),
                        color = if (message.fromUser) AuraTokens.Surface3 else AuraTokens.Surface2,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            message.text,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            color = AuraTokens.Paper,
                            fontFamily = Manrope,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                        )
                    }
                }
            }
            if (!state.streamingMessage.isNullOrBlank()) {
                item(key = "editor-streaming") {
                    Text(state.streamingMessage.orEmpty(), color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 14.sp)
                }
            } else if (state.isThinking) {
                item(key = "editor-thinking") {
                    Text("Aura is thinking…", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp)
                }
            }
            state.modelError?.let { error ->
                item(key = "editor-model-error") {
                    Text(error, color = MaterialTheme.colorScheme.error, fontSize = 9.sp)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(1_000) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message Aura…", fontSize = 10.sp) },
                enabled = state.isModelReady && !state.isThinking,
                singleLine = false,
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = AuraTokens.Paper,
                    unfocusedTextColor = AuraTokens.Paper,
                    focusedBorderColor = AuraTokens.Safelight,
                    unfocusedBorderColor = AuraTokens.Hairline,
                    cursorColor = AuraTokens.Safelight,
                    focusedContainerColor = AuraTokens.Surface2,
                    unfocusedContainerColor = AuraTokens.Surface2,
                ),
            )
            IconButton(
                onClick = {
                    if (state.isGeneratingResponse) {
                        onStopResponse()
                    } else {
                        val prompt = draft.trim()
                        if (prompt.isNotEmpty()) {
                            onSendMessage(prompt)
                            draft = ""
                        }
                    }
                },
                enabled = state.isGeneratingResponse || (state.isModelReady && !state.isThinking && draft.isNotBlank()),
            ) {
                if (state.isGeneratingResponse) {
                    Text("■", color = AuraTokens.Safelight)
                } else {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send message", tint = AuraTokens.Safelight)
                }
            }
        }
        Text(
            "The photo stays open while you chat. Use AI Tools to paint the eraser mask; chat currently works with text prompts.",
            color = AuraTokens.PaperFaint,
            fontFamily = Manrope,
            fontSize = 8.sp,
            lineHeight = 11.sp,
        )
    }
}


private enum class ToneTool(val label: String, val icon: ImageVector) {
    BRIGHTNESS("Brightness", Icons.Outlined.Brightness6),
    CONTRAST("Contrast", Icons.Outlined.Contrast),
    SATURATION("Saturation", Icons.Outlined.Palette),
    WARMTH("Warmth", Icons.Outlined.WbSunny),
}

@Composable
private fun EditorDrawerChip(
    label: String,
    badge: String?,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) AuraTokens.AngelicVeilMid else AuraTokens.Surface2)
            .border(1.dp, if (selected) AuraTokens.HairlineStrong else AuraTokens.Hairline, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) AuraTokens.Paper else AuraTokens.PaperMuted, modifier = Modifier.size(16.dp))
        Text(
            label,
            color = if (selected) AuraTokens.Paper else AuraTokens.PaperMuted,
            fontFamily = Manrope,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.sp,
        )
        if (badge != null) {
            Text(badge, color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp)
        }
    }
}

private enum class EditorMode(val label: String) {
    ADJUST("Adjust"), CROP("Crop"), AI("AI Tools"), CHAT("Aura Chat"),
}

@Composable
internal fun ToneSlider(label: String, value: Float, onValueChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 11.sp, modifier = Modifier.width(82.dp))
        HairlineSlider(value, onValueChange, Modifier.weight(1f).height(48.dp))
        Text(
            (if (value > 0f) "+" else "") + String.format(Locale.US, "%.2f", value),
            color = AuraTokens.Paper,
            fontFamily = JetBrainsMono,
            fontSize = 10.sp,
            modifier = Modifier.width(48.dp),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
internal fun HairlineSlider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun fromX(x: Float, width: Float): Float {
        val fraction = (x / width).coerceIn(0f, 1f)
        return ((if (rtl) 1f - fraction else fraction) * 2f - 1f).coerceIn(-1f, 1f)
    }
    Canvas(
        modifier.pointerInput(rtl) {
            detectTapGestures { onValueChange(fromX(it.x, size.width.toFloat())) }
        }.pointerInput(rtl) {
            detectDragGestures { change, _ ->
                change.consume()
                onValueChange(fromX(change.position.x, size.width.toFloat()))
            }
        },
    ) {
        val y = size.height / 2f
        val zero = size.width / 2f
        val visualValue = if (rtl) -value else value
        val knob = (visualValue + 1f) * 0.5f * size.width
        drawLine(AuraTokens.HairlineStrong, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        drawLine(AuraTokens.Safelight, Offset(zero, y), Offset(knob, y), 1.dp.toPx())
        drawLine(AuraTokens.PaperFaint, Offset(zero, y - 5.dp.toPx()), Offset(zero, y + 5.dp.toPx()), 1.dp.toPx())
        drawCircle(AuraTokens.Paper, 5.dp.toPx(), Offset(knob, y))
    }
}

@Composable
internal fun HoldCompareButton(text: String, onPressed: () -> Unit, onReleased: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(48.dp).border(1.dp, AuraTokens.HairlineStrong, RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    onPressed()
                    tryAwaitRelease()
                    onReleased()
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 10.sp)
    }
}

internal fun buildToneColorMatrix(brightness: Float, contrast: Float, saturation: Float, warmth: Float): ColorMatrix {
    fun identity() = Array(5) { row -> FloatArray(5) { col -> if (row == col) 1f else 0f } }
    fun multiply(a: Array<FloatArray>, b: Array<FloatArray>) = Array(5) { row ->
        FloatArray(5) { col -> (0..4).sumOf { k -> (a[row][k] * b[k][col]).toDouble() }.toFloat() }
    }
    val sat = identity()
    val s = (1f + saturation * 0.4f).coerceAtLeast(0f)
    val r = 0.213f * (1f - s)
    val g = 0.715f * (1f - s)
    val b = 0.072f * (1f - s)
    sat[0][0] = r + s; sat[0][1] = g; sat[0][2] = b
    sat[1][0] = r; sat[1][1] = g + s; sat[1][2] = b
    sat[2][0] = r; sat[2][1] = g; sat[2][2] = b + s

    val ctr = identity()
    val c = (1f + contrast * 0.45f).coerceAtLeast(0.05f)
    for (i in 0..2) { ctr[i][i] = c; ctr[i][4] = 0.5f * (1f - c) * 255f }

    val warm = identity()
    warm[0][0] = 1f + warmth * 0.12f
    warm[2][2] = 1f - warmth * 0.12f

    val bright = identity()
    val offset = brightness * 0.16f * 255f
    for (i in 0..2) bright[i][4] = offset

    val matrix = multiply(bright, multiply(warm, multiply(ctr, sat)))
    val values = FloatArray(20)
    for (row in 0..3) for (col in 0..4) values[row * 5 + col] = matrix[row][col]
    return ColorMatrix(values)
}
