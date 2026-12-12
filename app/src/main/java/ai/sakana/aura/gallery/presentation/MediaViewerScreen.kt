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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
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
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import ai.sakana.aura.gallery.R
import ai.sakana.aura.gallery.BuildConfig
import ai.sakana.aura.gallery.diagnostics.DiagnosticReportExporter
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.AuraToneColorMatrix
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import ai.sakana.aura.gallery.domain.recognition.AiSet
import ai.sakana.aura.gallery.domain.recognition.AiSetRules
import ai.sakana.aura.gallery.domain.recognition.DetectedFace
import ai.sakana.aura.gallery.domain.recognition.PersonCluster
import ai.sakana.aura.gallery.domain.recognition.SceneCluster
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import ai.sakana.aura.gallery.platform.MediaPermissionPolicy
import kotlin.math.abs
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import timber.log.Timber

@Composable
internal fun MediaViewerScreen(
    item: MediaItem,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onFavorite: () -> Unit,
    onEdit: () -> Unit,
    onEditVideo: () -> Unit = {},
    onDelete: () -> Unit,
    onAskAura: () -> Unit = {},
    versions: List<MediaVersionEntity> = emptyList(),
    isRestoringVersion: Boolean = false,
    onRestoreVersion: (MediaVersionEntity) -> Unit = {},
    itemPosition: Int = 1,
    itemCount: Int = 1,
    canNavigatePrevious: Boolean = false,
    canNavigateNext: Boolean = false,
    onNavigatePrevious: () -> Unit = {},
    onNavigateNext: () -> Unit = {},
    initialShowDetails: Boolean = false,
) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val density = LocalDensity.current
    var moreOpen by remember(item.contentUri) { mutableStateOf(false) }
    var showDetails by remember(item.contentUri, initialShowDetails) { mutableStateOf(initialShowDetails) }
    var showVersionHistory by remember(item.contentUri) { mutableStateOf(false) }
    var photoRetryCount by remember(item.contentUri) { mutableIntStateOf(0) }
    var videoRetryCount by remember(item.contentUri) { mutableIntStateOf(0) }
    var isVideoPreparing by remember(item.contentUri, videoRetryCount) { mutableStateOf(true) }
    var videoPlaybackFailed by remember(item.contentUri, videoRetryCount) { mutableStateOf(false) }
    val photoRequest = remember(item.contentUri, photoRetryCount) {
        ImageRequest.Builder(context)
            .data(item.contentUri.toUri())
            .memoryCacheKey(item.contentUri + "#retry-" + photoRetryCount)
            .build()
    }
    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Row(
            Modifier.fillMaxWidth().height(58.dp).background(AuraTokens.Surface2).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to gallery", tint = AuraTokens.Paper) }
            Column(Modifier.weight(1f)) {
                Text(dateHeading(java.time.Instant.ofEpochMilli(item.dateTakenEpochMillis).atZone(ZoneId.systemDefault()).toLocalDate()), color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                val timestamp = DateTimeFormatter.ofPattern("h:mm a", locale).withZone(ZoneId.systemDefault()).format(java.time.Instant.ofEpochMilli(item.dateTakenEpochMillis))
                Text("$timestamp · ${if (item.isVideo) "Video" else "Photo"} · $itemPosition/$itemCount", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp)
            }
            IconButton(onClick = { showDetails = true }) { Icon(Icons.Outlined.Info, "Media details", tint = AuraTokens.Paper) }
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).background(AuraTokens.Void).pointerInput(item.contentUri, canNavigatePrevious, canNavigateNext) {
                val swipeThreshold = with(density) { 64.dp.toPx() }
                var dragDistance = 0f
                var navigated = false
                detectHorizontalDragGestures(
                    onDragEnd = { dragDistance = 0f; navigated = false },
                    onDragCancel = { dragDistance = 0f; navigated = false },
                    onHorizontalDrag = { change, amount ->
                        dragDistance += amount
                        if (!navigated && abs(dragDistance) >= swipeThreshold) {
                            when {
                                dragDistance < 0f && canNavigateNext -> onNavigateNext()
                                dragDistance > 0f && canNavigatePrevious -> onNavigatePrevious()
                            }
                            navigated = true
                            change.consume()
                        }
                    },
                )
            },
            contentAlignment = Alignment.Center,
        ) {
            if (item.isVideo) {
                key(item.contentUri, videoRetryCount) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            android.widget.VideoView(viewContext).apply {
                                val controller = android.widget.MediaController(viewContext)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoURI(item.contentUri.toUri())
                                setOnPreparedListener { player ->
                                    isVideoPreparing = false
                                    player.isLooping = false
                                    start()
                                }
                                setOnErrorListener { _, what, extra ->
                                    isVideoPreparing = false
                                    videoPlaybackFailed = true
                                    Timber.w("Aura video playback failed (what=%d, extra=%d)", what, extra)
                                    true
                                }
                            }
                        },
                    )
                }
                if (isVideoPreparing && !videoPlaybackFailed) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(color = AuraTokens.Safelight)
                        Text(
                            stringResource(R.string.media_viewer_loading_video),
                            color = AuraTokens.PaperMuted,
                            fontFamily = Manrope,
                            fontSize = 12.sp,
                        )
                    }
                }
                if (videoPlaybackFailed) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(Icons.Outlined.BrokenImage, contentDescription = null, tint = AuraTokens.PaperMuted, modifier = Modifier.size(34.dp))
                        Text(
                            stringResource(R.string.media_viewer_unable_to_play_video),
                            color = AuraTokens.Paper,
                            fontFamily = Manrope,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(onClick = { videoRetryCount++ }) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            } else {
                ZoomableMedia(mediaKey = item.contentUri) {
                SubcomposeAsyncImage(
                    model = photoRequest,
                    contentDescription = item.displayName ?: stringResource(R.string.media_viewer_photo),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    loading = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(color = AuraTokens.Safelight)
                            Text(
                                stringResource(R.string.media_viewer_loading_photo),
                                color = AuraTokens.PaperMuted,
                                fontFamily = Manrope,
                                fontSize = 12.sp,
                            )
                        }
                    },
                    error = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Icon(
                                Icons.Outlined.BrokenImage,
                                contentDescription = null,
                                tint = AuraTokens.PaperMuted,
                                modifier = Modifier.size(34.dp),
                            )
                            Text(
                                stringResource(R.string.media_viewer_unable_to_load),
                                color = AuraTokens.Paper,
                                fontFamily = Manrope,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            )
                            TextButton(onClick = { photoRetryCount++ }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    },
                )
            }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(76.dp).background(AuraTokens.Surface2).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ViewerAction(Icons.Outlined.Share, "Share", onShare)
            ViewerAction(if (item.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, "Favorite", onFavorite)
            ViewerAction(
                if (item.isVideo) Icons.Outlined.Movie else Icons.Outlined.Edit,
                if (item.isVideo) "Edit video" else "Edit",
                if (item.isVideo) onEditVideo else onEdit,
            )
            ViewerAction(Icons.Outlined.DeleteOutline, "Delete", onDelete)
            Box {
                ViewerAction(Icons.Outlined.MoreVert, "More", onClick = { moreOpen = true })
                DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                    DropdownMenuItem(text = { Text("Details") }, onClick = { showDetails = true; moreOpen = false })
                    if (!item.isVideo) {
                        DropdownMenuItem(
                            text = { Text("Ask Aura about this photo") },
                            onClick = { moreOpen = false; onAskAura() },
                        )
                        DropdownMenuItem(
                            text = { Text("Version history · ${versions.size}") },
                            onClick = { showVersionHistory = true; moreOpen = false },
                        )
                    }
                    DropdownMenuItem(text = { Text("Open in another app") }, onClick = {
                        moreOpen = false
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(toShareableMediaUri(context, item.contentUri.toUri()), item.mimeType ?: if (item.isVideo) "video/*" else "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }
                    })
                }
            }
        }
    }
    if (showVersionHistory) {
        AlertDialog(
            onDismissRequest = { if (!isRestoringVersion) showVersionHistory = false },
            title = { Text("Version history") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "The gallery shows the latest version of this photo. Earlier edits and the original stay available here; restoring one makes it the latest version without overwriting the source.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                    )
                    if (versions.isEmpty()) {
                        Text("No saved edits yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    versions.forEach { version ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            AsyncImage(
                                model = version.versionContentUri.toUri(),
                                contentDescription = "Saved version preview",
                                modifier = Modifier.size(76.dp).clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                val label = when (version.operation) {
                                    "ORIGINAL" -> "Original photo · unchanged"
                                    "TONE_EDIT" -> "Tone edit"
                                    "AI_ERASE" -> "AI Erase"
                                    "RESTORE_VERSION" -> "Restored copy"
                                    else -> version.operation.replace('_', ' ').lowercase()
                                        .replaceFirstChar { it.uppercase() }
                                }
                                val created = DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", locale)
                                    .withZone(ZoneId.systemDefault())
                                    .format(java.time.Instant.ofEpochMilli(version.createdAtEpochMillis))
                                val isCurrentVersion = version.versionContentUri == item.contentUri
                                Text(
                                    if (isCurrentVersion) "CURRENT · $label" else label,
                                    color = if (isCurrentVersion) AuraTokens.Safelight else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(created, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Text("Model: ${version.modelId}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                val detail = if (version.operation == "RESTORE_VERSION") {
                                    if (version.prompt == "original-source") "Restored from the original photo" else "Restored from version #${version.prompt}"
                                } else {
                                    version.prompt
                                }
                                if (detail.isNotBlank()) {
                                    Text(
                                        detail,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (version.versionContentUri == item.contentUri) {
                                    Text(
                                        "Current generated output",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                } else {
                                    TextButton(
                                        onClick = { onRestoreVersion(version) },
                                        enabled = !isRestoringVersion,
                                    ) {
                                        Text(if (isRestoringVersion) "RESTORING…" else "MAKE THIS VERSION CURRENT")
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showVersionHistory = false },
                    enabled = !isRestoringVersion,
                ) { Text("Close") }
            },
        )
    }
    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("Media details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.displayName ?: "Untitled media")
                    Text("Folder: ${item.bucketName}")
                    Text("Type: ${item.mimeType ?: if (item.isVideo) "Video" else "Image"}")
                    Text("Size: ${Formatter.formatShortFileSize(context, item.sizeBytes)}")
                    if (item.width > 0 && item.height > 0) Text("Dimensions: ${item.width} × ${item.height}")
                    if (item.isVideo) Text("Duration: ${durationLabel(item.durationMillis)}")
                    Text("Stored on this device")
                }
            },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text("Close") } },
        )
    }
}

@Composable
internal fun ViewerAction(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Column(
        Modifier.width(64.dp).fillMaxHeight().clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = AuraTokens.Paper.copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(23.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, color = AuraTokens.Paper.copy(alpha = if (enabled) 1f else 0.35f), fontFamily = Manrope, fontSize = 9.sp)
    }
}
