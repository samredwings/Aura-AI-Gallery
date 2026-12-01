package ai.sakana.aura.gallery.presentation

import android.content.ClipData
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.core.app.ActivityCompat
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
import ai.sakana.aura.gallery.ui.edit.ExportProgressSheet
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.agent.AgentActionPolicy
import ai.sakana.aura.gallery.domain.agent.AgentToolResultSanitizer
import ai.sakana.aura.gallery.domain.agent.WebSearchPolicy
import ai.sakana.aura.gallery.domain.agent.ShotSequence
import ai.sakana.aura.gallery.data.local.EditHistoryEntity
import ai.sakana.aura.gallery.domain.editing.EditParams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ai.sakana.aura.gallery.ui.dedup.DuplicateReviewScreen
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

private enum class Destination { PHOTOS, ALBUMS, EXPLORE, AGENT, PEOPLE, AI_SETS, OPTIMIZE, SETTINGS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryRoute(viewModel: GalleryViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val agentViewModel: LocalAgentViewModel = hiltViewModel()
    val aiEraseViewModel: AiEraseViewModel = hiltViewModel()
    val agentState by agentViewModel.state.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    var access by remember { mutableStateOf(readMediaAccess(context)) }
    var mediaPermissionRequestCount by rememberSaveable { mutableIntStateOf(0) }
    var permissionPermanentlyDenied by rememberSaveable { mutableStateOf(false) }
    val items by viewModel.mediaItems.collectAsState()
    val trashedItems by viewModel.trashedItems.collectAsState()
    val visibleItems = if (MediaPermissionPolicy.canDisplayCachedMedia(access)) items else emptyList()
    val visibleTrashedItems = if (MediaPermissionPolicy.canDisplayCachedMedia(access)) trashedItems else emptyList()
    val webSearchPrivateValues = remember(visibleItems, visibleTrashedItems) {
        (visibleItems + visibleTrashedItems).flatMap { item ->
            listOfNotNull(item.contentUri, item.displayName, item.relativePath)
        }.distinct()
    }
    val refreshing by viewModel.isRefreshing.collectAsState()
    val error by viewModel.errorMessage.collectAsState()
    val sceneClusters by viewModel.sceneClusters.collectAsState()
    val savedAiSets by viewModel.aiSets.collectAsState()
    val detectedFaces by viewModel.detectedFaces.collectAsState()
    val personClusters by viewModel.personClusters.collectAsState()
    val savedPeople by viewModel.savedPeople.collectAsState()
    val recognitionProgress by viewModel.recognitionProgress.collectAsState()
    val duplicateReviewState by viewModel.duplicateReviewState.collectAsState()
    val exportProgress by viewModel.exportProgress.collectAsState()
    var destination by remember { mutableStateOf(Destination.PHOTOS) }
    var filter by remember { mutableStateOf(LibraryFilter.ALL) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activeAlbum by remember { mutableStateOf<ai.sakana.aura.gallery.domain.grouping.MediaAlbum?>(null) }
    var showRecentlyDeleted by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<MediaItem?>(null) }
    var editing by remember { mutableStateOf<MediaItem?>(null) }
    var aiErasing by remember { mutableStateOf<MediaItem?>(null) }
    var aiErasePrompt by remember { mutableStateOf("Remove the highlighted object, text or watermark from this photo.") }
    var continuationShotSuggestions by remember { mutableStateOf<List<ShotSequence>>(emptyList()) }
    val editorHistoryFlow: Flow<List<EditHistoryEntity>?> = remember(editing?.contentUri) {
        editing?.let { viewModel.observeEditHistory(it.contentUri) } ?: flowOf(null)
    }
    val editorHistory by editorHistoryFlow.collectAsState(initial = null)
    var pendingTrashUris by remember { mutableStateOf<List<String>?>(null) }
    var pendingWebSearchQuery by remember { mutableStateOf<String?>(null) }
    var webSearchError by remember { mutableStateOf<String?>(null) }
    var moreOpen by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50),
        viewModel::addPickedMedia,
    )
    val permissionRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
        { results ->
            access = readMediaAccess(context)
            val denied = results.filterValues { !it }.keys
            val activity = context as? android.app.Activity
            val permissionsWithRationale = if (activity == null) emptySet() else denied.filter {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
            }.toSet()
            permissionPermanentlyDenied = access == MediaAccessLevel.DENIED &&
                MediaPermissionPolicy.shouldOpenAppSettings(
                    hasRequestedBefore = mediaPermissionRequestCount > 1 && activity != null,
                    deniedPermissions = denied,
                    permissionsWithRationale = permissionsWithRationale,
                )
        },
    )
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val resumedAccess = readMediaAccess(context)
                access = resumedAccess
                if (resumedAccess != MediaAccessLevel.DENIED) {
                    permissionPermanentlyDenied = false
                    // Refresh the catalogue after returning from another app or a permission prompt.
                    // GalleryViewModel coalesces overlapping requests.
                    viewModel.refresh()
          