package ai.sakana.aura.gallery.presentation

import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.Image
import android.content.Intent
import android.provider.Settings
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.core.app.ActivityCompat
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ai.sakana.aura.gallery.R
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.ui.edit.ExportProgressSheet
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.agent.AgentActionPolicy
import ai.sakana.aura.gallery.domain.agent.AgentMediaSearch
import ai.sakana.aura.gallery.domain.agent.AgentToolResultSanitizer
import ai.sakana.aura.gallery.domain.agent.ContinuationShotAccessPolicy
import ai.sakana.aura.gallery.domain.agent.WebSearchPolicy
import ai.sakana.aura.gallery.domain.agent.ShotSequence
import ai.sakana.aura.gallery.data.local.EditHistoryEntity
import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ai.sakana.aura.gallery.ui.dedup.DuplicateReviewScreen
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import ai.sakana.aura.gallery.platform.MediaPermissionPolicy
import java.util.Locale
import timber.log.Timber


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryRoute(viewModel: GalleryViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val agentViewModel: LocalAgentViewModel = hiltViewModel()
    val aiEraseViewModel: AiEraseViewModel = hiltViewModel()
    val generationViewModel: GenerationIntelligenceViewModel = hiltViewModel()
    val imageStudioViewModel: ImageStudioViewModel = hiltViewModel()
    val agentState by agentViewModel.state.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    var access by remember { mutableStateOf(readMediaAccess(context)) }
    var grantedMediaTypes by remember { mutableStateOf(readGrantedMediaTypes(context)) }
    var partialAccessSnapshotReady by remember { mutableStateOf(access != MediaAccessLevel.PARTIAL) }
    var mediaPermissionRequestCount by rememberSaveable { mutableIntStateOf(0) }
    var permissionPermanentlyDenied by rememberSaveable { mutableStateOf(false) }
    val items by viewModel.mediaItems.collectAsState()
    val trashedItems by viewModel.trashedItems.collectAsState()
    // Keep this large permission-filtered collection stable across unrelated screen state changes.
    // DateGroupedMediaGrid memoizes its thousands of date-grouped rows by list identity.
    val mediaVisibility = remember(items, access, partialAccessSnapshotReady, grantedMediaTypes) {
        createGalleryMediaVisibilitySnapshot(
            items = items,
            accessLevel = access,
            partialSnapshotReady = partialAccessSnapshotReady,
            grantedMediaTypes = grantedMediaTypes,
        )
    }
    val visibleItems = mediaVisibility.items
    val visibleContentUris = mediaVisibility.contentUris
    val latestVisibleItems by rememberUpdatedState(visibleItems)
    val latestVisibleUris by rememberUpdatedState(visibleContentUris)
    val latestAccess by rememberUpdatedState(access)
    val visibleTrashedItems = remember(trashedItems, access, partialAccessSnapshotReady, grantedMediaTypes) {
        trashedItems.filter { item ->
            MediaPermissionPolicy.canDisplayMediaItem(
                sourceType = item.sourceType,
                mediaType = item.mediaType,
                accessLevel = access,
                partialSnapshotReady = partialAccessSnapshotReady,
                grantedMediaTypes = grantedMediaTypes,
            )
        }
    }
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
    // Persisted recognition/grouping rows are historical. Only expose complete groups whose
    // every referenced media item is still in the current user-visible allow-list.
    val visibleSceneClusters = remember(sceneClusters, visibleContentUris) {
        sceneClusters.filter { it.mediaUris.size >= 2 && it.mediaUris.all(visibleContentUris::contains) }
    }
    val visiblePersonClusters = remember(personClusters, visibleContentUris) {
        personClusters.filter { it.mediaUris.size >= 2 && it.mediaUris.all(visibleContentUris::contains) }
    }
    val visibleSavedPeople = remember(savedPeople, visibleContentUris) {
        savedPeople.filter { it.mediaUris.size >= 2 && it.mediaUris.all(visibleContentUris::contains) }
    }
    val visibleDetectedFaces = remember(detectedFaces, visibleContentUris) {
        detectedFaces.filter { it.contentUri in visibleContentUris }
    }
    val visibleSavedAiSets = remember(savedAiSets, visibleContentUris) {
        savedAiSets.filter { set ->
            set.mediaUris.size >= 2 && set.mediaUris.all(visibleContentUris::contains)
        }
    }
    val recognitionProgress by viewModel.recognitionProgress.collectAsState()
    val duplicateReviewState by viewModel.duplicateReviewState.collectAsState()
    val exportProgress by viewModel.exportProgress.collectAsState()
    var destination by remember { mutableStateOf(Destination.PHOTOS) }
    var age