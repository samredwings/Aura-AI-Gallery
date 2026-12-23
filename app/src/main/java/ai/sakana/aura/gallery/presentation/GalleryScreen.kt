package ai.sakana.aura.gallery.presentation

import android.Manifest
import android.app.Activity
import android.content.IntentSender
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.core.content.ContextCompat
import ai.sakana.aura.gallery.data.deduplication.MediaStoreDuplicateDeleteManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import android.provider.Settings
import android.provider.MediaStore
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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import ai.sakana.aura.gallery.domain.grouping.MediaAlbum
import ai.sakana.aura.gallery.domain.grouping.GalleryCollectionGrouping
import ai.sakana.aura.gallery.domain.agent.AgentActionPolicy
import ai.sakana.aura.gallery.domain.agent.AgentMediaSearch
import ai.sakana.aura.gallery.domain.agent.AgentAttachmentPolicy
import ai.sakana.aura.gallery.domain.agent.AgentVideoMediaContextPolicy
import ai.sakana.aura.gallery.domain.agent.AgentToolResultSanitizer
import ai.sakana.aura.gallery.domain.agent.AgentToolResultEnvelope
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
import ai.sakana.aura.gallery.data.mediastore.MediaStoreTrashPolicy
import ai.sakana.aura.gallery.platform.MediaPermissionPolicy
import java.util.Locale
import timber.log.Timber


private val MediaItemRouteSaver: Saver<MediaItem?, Any> = mapSaver(
    save = { item -> item?.let {
        mapOf(
            "id" to it.id, "uri" to it.contentUri, "name" to it.displayName, "mime" to it.mimeType,
            "size" to it.sizeBytes, "taken" to it.dateTakenEpochMillis, "width" to it.width,
            "height" to it.height, "favorite" to it.isFavorite, "type" to it.mediaType,
            "bucket" to it.bucketName, "path" to it.relativePath, "duration" to it.durationMillis,
            "trashed" to it.isTrashed, "auraTrashed" to it.isAuraTrashed,
            "systemTrashed" to it.isSystemTrashed, "trashedAt" to it.trashedAtEpochMillis,
            "modified" to it.dateModifiedEpochMillis, "source" to it.sourceType,
        )
    } ?: emptyMap() },
    restore = { saved ->
        val uri = saved["uri"] as? String
        if (uri.isNullOrBlank()) null else MediaItem(
            id = saved["id"] as? Long ?: 0L,
            contentUri = uri,
            displayName = saved["name"] as? String,
            mimeType = saved["mime"] as? String,
            sizeBytes = saved["size"] as? Long ?: 0L,
            dateTakenEpochMillis = saved["taken"] as? Long ?: 0L,
            width = saved["width"] as? Int ?: 0,
            height = saved["height"] as? Int ?: 0,
            isFavorite = saved["favorite"] as? Boolean ?: false,
            mediaType = saved["type"] as? String ?: "IMAGE",
            bucketName = saved["bucket"] as? String ?: "Other",
            relativePath = saved["path"] as? String ?: "",
            durationMillis = saved["duration"] as? Long ?: 0L,
            isTrashed = saved["trashed"] as? Boolean ?: false,
            isAuraTrashed = saved["auraTrashed"] as? Boolean ?: false,
            isSystemTrashed = saved["systemTrashed"] as? Boolean,
            trashedAtEpochMillis = saved["trashedAt"] as? Long ?: 0L,
            dateModifiedEpochMillis = saved["modified"] as? Long ?: 0L,
            sourceType = saved["source"] as? String ?: "MEDIA_STORE",
        )
    },
)

private val MediaAlbumRouteSaver: Saver<MediaAlbum?, Any> = mapSaver(
    save = { album -> album?.let {
        mapOf(
            "title" to it.title,
            "virtual" to it.isVirtual,
            "key" to it.stableKey,
            "customId" to it.customAlbumId,
            "memberUris" to it.customMemberUris,
        )
    } ?: emptyMap() },
    restore = { saved ->
        val title = saved["title"] as? String
        if (title.isNullOrBlank()) null else {
            val isVirtual = saved["virtual"] as? Boolean ?: false
            val key = saved["key"] as? String ?: "virtual:$title"
            val customId = saved["customId"] as? String
            val members = if (isVirtual || customId != null) emptyList() else listOf(
                MediaItem(Long.MIN_VALUE, "content://aura/album-restore", null, null, 0L, 0L, 0, 0, false,
                    relativePath = key.removePrefix("folder:")),
            )
            val memberUris = (saved["memberUris"] as? List<*>)?.filterIsInstance<String>().orEmpty()
            MediaAlbum(title, members, isVirtual, customId, memberUris)
        }
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryRoute(viewModel: GalleryViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val agentViewModel: LocalAgentViewModel = hiltViewModel()
    val aiEraseViewModel: AiEraseViewModel = hiltViewModel()
    val videoEditorViewModel: VideoEditorViewModel = hiltViewModel()
    val generationViewModel: GenerationIntelligenceViewModel = hiltViewModel()
    val imageStudioViewModel: ImageStudioViewModel = hiltViewModel()
    val agentState by agentViewModel.state.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val duplicateDeleteManager = remember(context) { MediaStoreDuplicateDeleteManager(context.applicationContext) }
    val pendingDeleteApproval = remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var pendingLegacyDeleteUris by remember { mutableStateOf<List<String>>(emptyList()) }

    val deleteApprovalLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        pendingDeleteApproval.value?.complete(result.resultCode == Activity.RESULT_OK)
        pendingDeleteApproval.value = null
    }
    val requestDeleteApproval: suspend (IntentSender) -> Boolean = { sender ->
        val completion = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main.immediate) {
            pendingDeleteApproval.value = completion
            try {
                deleteApprovalLauncher.launch(IntentSenderRequest.Builder(sender).build())
            } catch (_: Exception) {
                pendingDeleteApproval.value = null
                completion.complete(false)
            }
        }
        completion.await()
    }
    val pendingMediaStoreApproval = remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val mediaStoreApprovalLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        pendingMediaStoreApproval.value?.complete(result.resultCode == Activity.RESULT_OK)
        pendingMediaStoreApproval.value = null
        // Android owns the resulting state, even if process recreation lost the in-memory waiter.
        coroutineScope.launch { viewModel.refresh() }
    }
    val requestMediaStoreApproval: suspend (IntentSender) -> Boolean = { sender ->
        val completion = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main.immediate) {
            pendingMediaStoreApproval.value = completion
            try {
                mediaStoreApprovalLauncher.launch(IntentSenderRequest.Builder(sender).build())
            } catch (_: Exception) {
                pendingMediaStoreApproval.value = null
                completion.complete(false)
            }
        }
        completion.await()
    }
    val performDuplicateDelete: suspend (List<String>) -> Unit = { uris ->
        try {
            val result = duplicateDeleteManager.delete(uris, requestDeleteApproval)
            when {
                result.deletedCount > 0 -> {
                    viewModel.refresh()
                    val message = buildString {
                        append("Deleted ${result.deletedCount} duplicate files.")
                        if (result.failedCount > 0) append(" ${result.failedCount} could not be deleted.")
                        if (result.cancelled) append(" Remaining deletions were cancelled.")
                        append(" Storage usage will update after the gallery refresh.")
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
                result.cancelled -> Toast.makeText(context, "Deletion cancelled. No further files were deleted.", Toast.LENGTH_SHORT).show()
                result.requiresLegacyWritePermission -> Toast.makeText(context, "Storage write permission is required on this Android version.", Toast.LENGTH_LONG).show()
                result.failedCount > 0 -> Toast.makeText(context, "Could not delete ${result.failedCount} duplicate files.", Toast.LENGTH_LONG).show()
                else -> Toast.makeText(context, "No duplicate files were deleted.", Toast.LENGTH_SHORT).show()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            viewModel.refresh()
            Toast.makeText(context, error.message ?: "Could not delete the selected duplicates.", Toast.LENGTH_LONG).show()
        }
    }
    val legacyDeletePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val uris = pendingLegacyDeleteUris
        pendingLegacyDeleteUris = emptyList()
        if (granted && uris.isNotEmpty()) {
            coroutineScope.launch { performDuplicateDelete(uris) }
        } else if (!granted) {
            Toast.makeText(context, "Storage write permission is required to delete files on this Android version.", Toast.LENGTH_LONG).show()
        }
    }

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
    val savedCustomAlbums by viewModel.customAlbums.collectAsState()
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
    val visibleCustomAlbums = remember(savedCustomAlbums, visibleItems) {
        savedCustomAlbums.map { album ->
            val memberUris = album.mediaUris.toHashSet()
            MediaAlbum(
                title = album.name,
                items = visibleItems.filter { it.contentUri in memberUris },
                isVirtual = false,
                customAlbumId = album.id,
                customMemberUris = album.mediaUris,
            )
        }
    }
    val displayedAlbums = remember(visibleItems, visibleCustomAlbums) {
        GalleryCollectionGrouping.buildAlbums(visibleItems) + visibleCustomAlbums
    }
    val recognitionProgress by viewModel.recognitionProgress.collectAsState()
    val duplicateReviewState by viewModel.duplicateReviewState.collectAsState()
    val exportProgress by viewModel.exportProgress.collectAsState()
    var destination by rememberSaveable { mutableStateOf(Destination.PHOTOS) }
    val photosGridState = rememberLazyGridState()
    var agentReturnDestination by rememberSaveable { mutableStateOf(Destination.PHOTOS) }
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    val agentShortcutMedia = remember(selected, visibleItems) {
        selected.singleOrNull()?.let { uri -> visibleItems.firstOrNull { it.contentUri == uri } }
    }
    var activeAlbum by rememberSaveable(stateSaver = MediaAlbumRouteSaver) { mutableStateOf<MediaAlbum?>(null) }
    LaunchedEffect(displayedAlbums, activeAlbum?.stableKey) {
        val restoredKey = activeAlbum?.stableKey ?: return@LaunchedEffect
        val resolved = displayedAlbums.firstOrNull { it.stableKey == restoredKey }
        if (resolved != null && activeAlbum != resolved) {
            activeAlbum = resolved
        } else if (resolved == null && restoredKey.startsWith("custom:")) {
            activeAlbum = null
        }
    }
    var showRecentlyDeleted by remember { mutableStateOf(false) }
    var viewing by rememberSaveable(stateSaver = MediaItemRouteSaver) { mutableStateOf<MediaItem?>(null) }
    var agentContextMedia by remember { mutableStateOf<MediaItem?>(null) }
    var activeAgentEditJobId by rememberSaveable { mutableStateOf<String?>(null) }
    var showMediaInfoInitially by remember { mutableStateOf(false) }
    var editing by rememberSaveable(stateSaver = MediaItemRouteSaver) { mutableStateOf<MediaItem?>(null) }
    var videoEditing by rememberSaveable(stateSaver = MediaItemRouteSaver) { mutableStateOf<MediaItem?>(null) }
    var aiErasing by rememberSaveable(stateSaver = MediaItemRouteSaver) { mutableStateOf<MediaItem?>(null) }
    LaunchedEffect(activeAgentEditJobId, aiErasing?.contentUri) {
        aiEraseViewModel.bindAgentEditJob(activeAgentEditJobId)
    }
    LaunchedEffect(activeAgentEditJobId, videoEditing?.contentUri) {
        videoEditorViewModel.bindAgentEditJob(activeAgentEditJobId)
    }
    var aiErasePrompt by remember { mutableStateOf("Remove the highlighted object, text or watermark from this photo.") }
    var continuationShotSuggestions by remember { mutableStateOf<List<ShotSequence>>(emptyList()) }
    var showContinuationShotReview by rememberSaveable { mutableStateOf(false) }
    var findingContinuationShots by remember { mutableStateOf(false) }
    var continuationShotError by remember { mutableStateOf<String?>(null) }
    val editorHistoryFlow: Flow<List<EditHistoryEntity>?> = remember(editing?.contentUri) {
        editing?.let { viewModel.observeEditHistory(it.contentUri) } ?: flowOf(null)
    }
    val editorHistory by editorHistoryFlow.collectAsState(initial = null)
    val viewerVersionsFlow: Flow<List<MediaVersionEntity>> = remember(viewing?.contentUri) {
        viewing?.takeUnless { it.isTrashed }?.let { viewModel.observeMediaVersions(it.contentUri) } ?: flowOf(emptyList())
    }
    val viewerVersions by viewerVersionsFlow.collectAsState(initial = emptyList())
    var pendingTrashItems by remember { mutableStateOf<List<MediaItem>?>(null) }
    var pendingWebSearchQuery by remember { mutableStateOf<String?>(null) }
    var webSearchError by remember { mutableStateOf<String?>(null) }
    var moreOpen by remember { mutableStateOf(false) }
    var pendingAgentNavigationScreen by rememberSaveable { mutableStateOf<String?>(null) }

    val requestSystemTrashState: suspend (List<MediaItem>, Boolean) -> Set<String> = { requestedItems, shouldTrash ->
        val systemUris = requestedItems.distinctBy(MediaItem::contentUri)
            .filter { item ->
                if (shouldTrash) {
                    MediaStoreTrashPolicy.isSystemTrashEligible(item.sourceType, item.contentUri, Build.VERSION.SDK_INT)
                } else {
                    item.isSystemTrashed == true &&
                        MediaStoreTrashPolicy.isSystemTrashEligible(item.sourceType, item.contentUri, Build.VERSION.SDK_INT)
                }
            }
            .map(MediaItem::contentUri)
        val approvedUris = linkedSetOf<String>()
        for (batch in systemUris.chunked(MediaStoreTrashPolicy.MAX_SYSTEM_TRASH_BATCH_SIZE)) {
            val approved = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val request = MediaStore.createTrashRequest(
                        context.contentResolver,
                        batch.map(Uri::parse),
                        shouldTrash,
                    )
                    requestMediaStoreApproval(request.intentSender)
                } else {
                    false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Toast.makeText(
                    context,
                    error.message ?: "Android couldn't start the media recovery request.",
                    Toast.LENGTH_LONG,
                ).show()
                false
            }
            if (!approved) break
            approvedUris += batch
        }
        approvedUris
    }
    val moveItemsToTrash: suspend (List<MediaItem>) -> Unit = { requestedItems ->
        val selection = MediaStoreTrashPolicy.classify(requestedItems, Build.VERSION.SDK_INT)
        val systemApproved = requestSystemTrashState(requestedItems, true)
        requestedItems.distinctBy(MediaItem::contentUri).forEach { item ->
            when (item.contentUri) {
                in selection.auraOnlyContentUris -> viewModel.moveToTrash(item.contentUri)
                in systemApproved -> viewModel.moveToTrash(item.contentUri, systemTrashApproved = true)
            }
        }
        val deniedCount = selection.systemManagedContentUris.count { it !in systemApproved }
        if (deniedCount > 0) {
            Toast.makeText(
                context,
                "$deniedCount item(s) stayed in the library because Android trash approval wasn't granted.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    val restoreItemsFromTrash: suspend (List<MediaItem>) -> Unit = { requestedItems ->
        val distinctItems = requestedItems.distinctBy(MediaItem::contentUri)
        val systemApproved = requestSystemTrashState(distinctItems.filter { it.isSystemTrashed == true }, false)
        val deniedCount = distinctItems.count { it.isSystemTrashed == true && it.contentUri !in systemApproved }
        distinctItems.forEach { item ->
            if (item.isSystemTrashed != true || item.contentUri in systemApproved) {
                viewModel.restoreFromTrash(item.contentUri)
            }
        }
        if (deniedCount > 0) {
            Toast.makeText(
                context,
                "$deniedCount item(s) remain in Recently Deleted because Android restore approval wasn't granted.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    fun openAgent(media: MediaItem? = null) {
        agentReturnDestination = destination.takeUnless { it == Destination.AGENT } ?: Destination.PHOTOS
        agentContextMedia = media ?: agentShortcutMedia?.takeUnless(MediaItem::isVideo)
        selected = emptySet()
        moreOpen = false
        destination = Destination.AGENT
    }

    fun applyAgentNavigation(screen: String): String {
        when (screen.trim().lowercase(Locale.ROOT).replace(' ', '_')) {
            "photos", "library", "gallery", "favorites", "favourites", "videos" -> {
                destination = Destination.PHOTOS
                filter = when (screen.trim().lowercase(Locale.ROOT)) {
                    "favorites", "favourites" -> LibraryFilter.FAVORITES
                    "videos" -> LibraryFilter.VIDEOS
                    else -> LibraryFilter.ALL
                }
                showRecentlyDeleted = false
            }
            "albums" -> destination = Destination.ALBUMS
            "explore" -> destination = Destination.EXPLORE
            "people" -> destination = Destination.PEOPLE
            "ai_sets", "sets" -> destination = Destination.AI_SETS
            "optimize", "duplicates" -> destination = Destination.OPTIMIZE
            "settings" -> destination = Destination.SETTINGS
            "recently_deleted", "trash", "recycle_bin" -> showRecentlyDeleted = true
            "agent" -> openAgent(agentContextMedia ?: agentShortcutMedia)
            else -> error("Aura doesn't have a screen named $screen.")
        }
        return "Opened $screen."
    }

    fun requestAgentNavigation(screen: String): String {
        val hasBlockingOverlay = viewing != null || editing != null || videoEditing != null ||
            aiErasing != null || activeAlbum != null || showRecentlyDeleted || pendingTrashItems != null
        if (hasBlockingOverlay) {
            pendingAgentNavigationScreen = screen
            return "Navigation to $screen needs your confirmation because a media viewer, album or editor is open. Nothing was closed or changed yet."
        }
        return applyAgentNavigation(screen)
    }

    fun openSavedVersion(uri: String, operation: String) {
        coroutineScope.launch {
            val sourceItem = aiErasing ?: editing ?: viewing ?: agentContextMedia
            var saved = viewModel.mediaItems.value.firstOrNull { it.contentUri == uri }
            if (saved == null) {
                viewModel.refreshAndAwait()
                saved = viewModel.mediaItems.value.firstOrNull { it.contentUri == uri }
            }

            // MediaStore may lag behind the completed writer. The returned content URI is already
            // published, so open it directly after verifying read access rather than telling the
            // user that the edit is missing. A later gallery refresh will add the normal gallery row.
            val openedItem = saved ?: sourceItem?.let { source ->
                val resultUri = Uri.parse(uri)
                val readable = runCatching {
                    context.contentResolver.openInputStream(resultUri)?.use { input ->
                        check(input.read() >= 0) { "The edited image is empty." }
                    } ?: error("The edited image is not readable yet.")
                }.isSuccess
                if (!readable) {
                    null
                } else {
                    val now = System.currentTimeMillis()
                    val resultName = "Aura edit · " + (source.displayName ?: "Photo")
                    source.copy(
                        contentUri = uri,
                        displayName = resultName,
                        mimeType = context.contentResolver.getType(resultUri) ?: source.mimeType ?: "image/jpeg",
                        sizeBytes = runCatching {
                            context.contentResolver.openAssetFileDescriptor(resultUri, "r")?.use { it.length }
                        }.getOrNull()?.takeIf { it >= 0L } ?: source.sizeBytes,
                        dateTakenEpochMillis = now,
                        dateModifiedEpochMillis = now,
                        isFavorite = false,
                        bucketName = "Aura AI Edits",
                        relativePath = "Pictures/Aura AI Edits",
                        isTrashed = false,
                        trashedAtEpochMillis = 0L,
                    )
                }
            }

            if (openedItem != null) {
                viewModel.dismissExportProgress()
                aiErasing = null
                editing = null
                viewing = openedItem
                agentContextMedia = openedItem
                agentViewModel.addSystemMessage(
                    operation + " saved successfully. Aura opened the edited image and confirmed its version-history record; it is the latest version. The original is preserved."
                )
            } else {
                agentViewModel.addSystemMessage(
                    operation + " did not produce a readable image. No success was reported; the original remains unchanged. Check the save error and try again."
                )
                Timber.w("Saved Aura version %s could not be read after the MediaStore refresh", uri)
            }
        }
    }

    fun openSavedVideo(uri: String, operation: String) {
        coroutineScope.launch {
            val sourceItem = videoEditing ?: viewing
            var saved = viewModel.mediaItems.value.firstOrNull { it.contentUri == uri }
            if (saved == null) {
                viewModel.refreshAndAwait()
                saved = viewModel.mediaItems.value.firstOrNull { it.contentUri == uri }
            }
            val openedItem = saved ?: sourceItem?.let { source ->
                val resultUri = Uri.parse(uri)
                val readable = runCatching {
                    context.contentResolver.openInputStream(resultUri)?.use { input ->
                        check(input.read() >= 0) { "The edited video is empty." }
                    } ?: error("The edited video is not readable yet.")
                }.isSuccess
                if (!readable) null else {
                    val now = System.currentTimeMillis()
                    source.copy(
                        contentUri = uri,
                        displayName = "Aura video edit · " + (source.displayName ?: "Video"),
                        mimeType = context.contentResolver.getType(resultUri) ?: "video/mp4",
                        sizeBytes = runCatching {
                            context.contentResolver.openAssetFileDescriptor(resultUri, "r")?.use { it.length }
                        }.getOrNull()?.takeIf { it >= 0L } ?: source.sizeBytes,
                        dateTakenEpochMillis = now,
                        dateModifiedEpochMillis = now,
                        isFavorite = false,
                        mediaType = "VIDEO",
                        bucketName = "Aura AI Edits",
                        relativePath = "Movies/Aura AI Edits",
                        isTrashed = false,
                        trashedAtEpochMillis = 0L,
                    )
                }
            }
            if (openedItem != null) {
                videoEditorViewModel.clearResult()
                videoEditing = null
                viewing = openedItem
                agentContextMedia = openedItem
                agentViewModel.addSystemMessage("$operation saved successfully as a new video. The original video is preserved.")
            } else {
                agentViewModel.addSystemMessage("$operation did not produce a readable video. The original remains unchanged.")
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50),
        viewModel::addPickedMedia,
    )
    val permissionRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
        { results ->
            val previousAccess = access
            access = readMediaAccess(context)
            grantedMediaTypes = readGrantedMediaTypes(context)
            if (previousAccess == MediaAccessLevel.PARTIAL && access == MediaAccessLevel.PARTIAL) {
                partialAccessSnapshotReady = false
                viewModel.resetPermissionScopedAnalysis()
                coroutineScope.launch {
                    val refreshed = viewModel.refreshAndAwait()
                    if (access == MediaAccessLevel.PARTIAL) partialAccessSnapshotReady = refreshed
                }
            }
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
        // Ignore the initial lifecycle catch-up notification. Initial media indexing is owned by
        // LaunchedEffect(access), while this observer refreshes only after a real foreground return.
        var skipInitialResumeRefresh = lifecycleOwner.lifecycle.currentState
            .isAtLeast(Lifecycle.State.RESUMED)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    agentViewModel.onAppResumed()
                    val skipResumeRefresh = skipInitialResumeRefresh
                    skipInitialResumeRefresh = false
                    val previousAccess = access
                    val resumedAccess = readMediaAccess(context)
                    access = resumedAccess
                    grantedMediaTypes = readGrantedMediaTypes(context)
                    val shouldRefresh = GalleryResumeRefreshPolicy.shouldRefreshAfterResume(
                        skipInitialResume = skipResumeRefresh,
                        previousAccess = previousAccess,
                        resumedAccess = resumedAccess,
                    )
                    if (resumedAccess == MediaAccessLevel.PARTIAL && shouldRefresh) {
                        partialAccessSnapshotReady = false
                        viewModel.resetPermissionScopedAnalysis()
                        coroutineScope.launch {
                            val refreshed = viewModel.refreshAndAwait()
                            if (access == MediaAccessLevel.PARTIAL) partialAccessSnapshotReady = refreshed
                        }
                    } else if (resumedAccess == MediaAccessLevel.FULL) {
                        permissionPermanentlyDenied = false
                        if (shouldRefresh) viewModel.refresh()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> agentViewModel.onAppBackgrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(access) {
        when (access) {
            MediaAccessLevel.FULL -> {
                partialAccessSnapshotReady = true
                viewModel.refresh()
            }
            MediaAccessLevel.PARTIAL -> {
                partialAccessSnapshotReady = false
                viewModel.resetPermissionScopedAnalysis()
                val refreshed = viewModel.refreshAndAwait()
                if (access == MediaAccessLevel.PARTIAL) partialAccessSnapshotReady = refreshed
            }
            MediaAccessLevel.DENIED -> {
                partialAccessSnapshotReady = false
                viewModel.resetPermissionScopedAnalysis()
                destination = Destination.PHOTOS
                selected = emptySet()
                activeAlbum = null
                showRecentlyDeleted = false
                viewing = null
                editing = null
                aiErasing = null
                pendingTrashItems = null
                pendingWebSearchQuery = null
                webSearchError = null
                continuationShotSuggestions = emptyList()
                showContinuationShotReview = false
                findingContinuationShots = false
                continuationShotError = null
            }
        }
    }

    val chooseMedia = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    }
    val requestAccess = {
        if (permissionPermanentlyDenied) {
            val settingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
            }
            context.startActivity(settingsIntent)
        } else {
            mediaPermissionRequestCount += 1
            permissionRequest.launch(MediaPermissionPolicy.requiredPermissions(Build.VERSION.SDK_INT).toTypedArray())
        }
    }

    suspend fun executeAgentActions(actions: List<PendingAgentAction>) {
        if (actions.isEmpty()) return
        val results = mutableListOf<Pair<String, String>>()
        val originalPrompt = actions.first().originalUserPrompt
        actions.forEach { action ->
            val args = action.arguments
            val result = try {
                val value = when (action.tool) {
                    "navigate" -> requestAgentNavigation(args["screen"].orEmpty())
                    "search_media" -> {
                        val matches = AgentMediaSearch.matchingMedia(args["query"].orEmpty(), args["media_type"].orEmpty(), visibleItems)
                            .sortedByDescending(MediaItem::dateTakenEpochMillis).take(16)
                        val array = org.json.JSONArray()
                        matches.forEach { item ->
                            array.put(org.json.JSONObject()
                                .put("uri", item.contentUri)
                                .put("name", item.displayName ?: "Untitled")
                                .put("type", if (item.isVideo) "video" else "photo")
                                .put("folder", item.bucketName)
                                .put("captured_at", item.dateTakenEpochMillis))
                        }
                        org.json.JSONObject().put("ok", true).put("count", matches.size).put("items", array).toString()
                    }
                    "open_latest_media" -> {
                        val mediaType = args["media_type"].orEmpty().ifBlank { "photo" }
                        val query = args["query"].orEmpty()
                        val namedMatches = AgentMediaSearch.matchingMedia(query, mediaType, visibleItems)
                        val matches = when {
                            namedMatches.isNotEmpty() -> namedMatches
                            mediaType == "photo" && AgentMediaSearch.requestsMultiplePeople(query) ->
                                AgentMediaSearch.matchingPhotosWithAtLeastFaces(visibleItems, detectedFaces)
                            else -> emptyList()
                        }
                        val latest = matches.maxByOrNull(MediaItem::dateTakenEpochMillis)
                        if (latest == null) {
                            if (query.isBlank()) error("No matching media is available on this device.")
                            else if (mediaType == "photo" && AgentMediaSearch.requestsMultiplePeople(query) && detectedFaces.isEmpty()) {
                                error("No local face samples are indexed yet. Run 'recognize faces' first, then ask Aura to open a photo with two or more detected faces.")
                            } else if (mediaType == "photo" && AgentMediaSearch.requestsMultiplePeople(query)) {
                                error("No accessible photo with at least two detected faces was found. No image was opened.")
                            } else {
                                error("No accessible $mediaType matches '$query' in your photo names, albums or folders. Nothing was opened.")
                            }
                        }
                        viewing = latest
                        "Opened ${latest.displayName ?: if (latest.isVideo) "latest video" else "latest photo"}."
                    }
                    "open_ai_erase" -> {
                        val query = args["query"].orEmpty()
                        val currentPhoto = agentContextMedia?.takeUnless(MediaItem::isVideo)
                            ?.takeIf { current -> visibleItems.any { it.contentUri == current.contentUri } }
                        val found = currentPhoto.takeIf { AgentMediaContextPolicy.isCurrentPhotoReference(query) }
                            ?: AgentMediaSearch.matchingMedia(query, "photo", visibleItems)
                                .maxByOrNull(MediaItem::dateTakenEpochMillis)
                            ?: error("I couldn't find an accessible photo matching this request. Open the photo first or choose one from the gallery.")
                        check(agentViewModel.markEditJobEditorOpened(action.id, found.contentUri)) {
                            "This AI Erase plan is no longer approved. Ask Aura to prepare it again."
                        }
                        activeAgentEditJobId = action.id
                        aiErasePrompt = args["operation"] ?: originalPrompt
                        aiErasing = found
                        editing = null
                        viewing = null
                        "Opened ${found.displayName ?: "the selected photo"} in AI Erase. Paint over the object or detect text, then review and save a separate copy."
                    }
                    "open_tone_editor" -> {
                        val query = args["query"].orEmpty()
                        val currentPhoto = agentContextMedia?.takeUnless(MediaItem::isVideo)
                            ?.takeIf { current -> visibleItems.any { it.contentUri == current.contentUri } }
                        val found = currentPhoto.takeIf { AgentMediaContextPolicy.isCurrentPhotoReference(query) }
                            ?: AgentMediaSearch.matchingMedia(query, "photo", visibleItems)
                                .maxByOrNull(MediaItem::dateTakenEpochMillis)
                            ?: error("I couldn't find an accessible photo to edit. Open a photo first or choose one from the gallery.")
                        check(agentViewModel.markEditJobEditorOpened(action.id, found.contentUri)) {
                            "This tone-edit plan is no longer approved. Ask Aura to prepare it again."
                        }
                        activeAgentEditJobId = action.id
                        editing = found
                        viewing = null
                        "Opened ${found.displayName ?: "the selected photo"} in Aura's non-destructive tone editor. Adjust the preview and save a new version."
                    }
                    "open_video_editor" -> {
                        val query = args["query"].orEmpty()
                        val currentVideo = agentContextMedia?.takeIf(MediaItem::isVideo)
                            ?.takeIf { current -> visibleItems.any { it.contentUri == current.contentUri } }
                        val found = if (AgentVideoMediaContextPolicy.isCurrentVideoReference(query)) {
                            currentVideo ?: error("The selected video is no longer available to Aura. Reopen it from the accessible gallery and try again.")
                        } else {
                            AgentMediaSearch.matchingMedia(query, "video", visibleItems)
                                .maxByOrNull(MediaItem::dateTakenEpochMillis)
                        } ?: error("I couldn't find an accessible video matching this request. Open a video first or ask me to find one by name.")
                        check(agentViewModel.markEditJobEditorOpened(action.id, found.contentUri)) {
                            "This video-edit plan is no longer approved. Ask Aura to prepare it again."
                        }
                        activeAgentEditJobId = action.id
                        videoEditing = found
                        aiErasing = null
                        editing = null
                        viewing = null
                        "Opened ${found.displayName ?: "the selected video"} in Video Studio. Choose an edit and apply it there; nothing has been uploaded or changed yet."
                    }
                    "refresh_library" -> {
                        if (access == MediaAccessLevel.DENIED) error("Grant Aura media access before refreshing the device library.")
                        viewModel.refresh()
                        "Started a local refresh of your device media index."
                    }
                    "analyze_library" -> {
                        when (args["destination"].orEmpty()) {
                            "people" -> destination = Destination.PEOPLE
                            "ai_sets", "sets" -> destination = Destination.AI_SETS
                        }
                        if (visibleItems.isEmpty()) error("No accessible media is indexed yet. Add media or grant access before analysis.")
                        if (recognitionProgress.isRunning) "On-device face and scene analysis is already running for the accessible library."
                        else {
                            viewModel.analyzeLibrary(visibleItems)
                            "Started on-device face and scene analysis for ${visibleItems.size} accessible media items."
                        }
                    }
                    "scan_duplicates" -> {
                        if (visibleItems.isEmpty()) error("No accessible media is indexed yet. Add media or grant access before scanning.")
                        if (duplicateReviewState.isScanning) "A duplicate scan is already running."
                        else {
                            destination = Destination.OPTIMIZE
                            if (args["mode"].equals("similar", ignoreCase = true)) viewModel.scanSimilarPhotos(latestVisibleUris) else viewModel.scanExactDuplicates(latestVisibleUris)
                            "Opened Optimize and started a read-only ${args["mode"] ?: "exact"} duplicate scan."
                        }
                    }
                    "find_continuation_shots" -> {
                        val permittedPhotoUris = latestVisibleItems.filterNot(MediaItem::isVideo)
                            .map(MediaItem::contentUri).toSet()
                        continuationShotSuggestions = ContinuationShotAccessPolicy.filter(
                            viewModel.findContinuationShotSuggestions(),
                            permittedPhotoUris,
                        ).map { sequence ->
                            sequence.copy(contentUris = sequence.contentUris.take(AgentToolResultSanitizer.MAX_GROUP_MEDIA_ITEMS))
                        }
                        val groups = org.json.JSONArray()
                        continuationShotSuggestions
                            .take(AgentToolResultSanitizer.MAX_SUGGESTION_GROUPS)
                            .forEachIndexed { index, sequence ->
                            val members = visibleItems
                                .filter { it.contentUri in sequence.contentUris && !it.isVideo }
                                .take(AgentToolResultSanitizer.MAX_GROUP_MEDIA_ITEMS)
                            groups.put(org.json.JSONObject()
                                .put("group_index", index)
                                .put("count", members.size)
                                .put("start_time", sequence.startEpochMillis)
                                .put("end_time", sequence.endEpochMillis)
                                .put("media", org.json.JSONArray().also { array ->
                                    members.forEach { array.put(org.json.JSONObject().put("name", it.displayName ?: "Untitled").put("uri", it.contentUri)) }
                                }))
                        }
                        org.json.JSONObject().put("ok", true).put("suggestions", groups).toString()
                    }
                    "save_continuation_set" -> {
                        if (!AgentActionPolicy.authorizeContinuationSave(originalPrompt)) {
                            error("I won't save a continuation set unless your request explicitly asks me to save, create, or add the suggested group.")
                        }
                        val index = args["group_index"]?.toIntOrNull() ?: error("Choose a continuation group index from the suggestions first.")
                        val group = continuationShotSuggestions.getOrNull(index) ?: error("That continuation group is no longer available. Run the search again.")
                        if (latestAccess == MediaAccessLevel.DENIED) error("Grant Aura media access again before saving continuation shots.")
                        val currentlyPermittedUris = latestVisibleItems.filterNot(MediaItem::isVideo)
                            .map(MediaItem::contentUri).toSet()
                        val safeUris = ContinuationShotAccessPolicy.requirePermitted(group.contentUris, currentlyPermittedUris)
                        val name = args["name"].orEmpty().ifBlank { "Continuation ${index + 1}" }
                        viewModel.saveAiSetForAgent(name, safeUris, currentlyPermittedUris)
                        "Saved '$name' as a user-confirmed AI Set with ${safeUris.size} shots."
                    }
                    "move_media_to_trash" -> {
                        if (!AgentActionPolicy.authorizeTrash(originalPrompt)) error("I won't move media to Trash because your original request didn't explicitly ask to delete, trash, or move it to Recently Deleted.")
                        val query = args["query"].orEmpty()
                        val matches = if (query.equals("selected", true)) visibleItems.filter { it.contentUri in selected }
                            else AgentMediaSearch.matchingMedia(query, "all", visibleItems)
                        if (matches.isEmpty()) error("No matching photos or videos were found. Nothing was moved.")
                        pendingTrashItems = matches.distinctBy(MediaItem::contentUri)
                        "Found ${matches.size} matching item(s). Review the Recently Deleted confirmation in Aura to move them into the recoverable bin. Permanent deletion is not available."
                    }
                    "restore_from_trash" -> {
                        val matches = AgentMediaSearch.matchingMedia(args["query"].orEmpty(), "all", visibleTrashedItems)
                        if (matches.isEmpty()) error("No matching items were found in Recently Deleted.")
                        coroutineScope.launch { restoreItemsFromTrash(matches) }
                        "Requested Android-approved restore for ${matches.size} item(s) from Recently Deleted."
                    }
                    "open_settings" -> { destination = Destination.SETTINGS; "Opened Aura Settings." }
                    "search_web" -> {
                        val query = args["query"].orEmpty()
                        val policyError = WebSearchPolicy.validationError(query, webSearchPrivateValues)
                        if (policyError != null) error(policyError)
                        if (pendingWebSearchQuery != null) error("A web search is already waiting for your confirmation.")
                        pendingWebSearchQuery = query.trim()
                        "Waiting for your confirmation. No browser was opened and no search query was sent."
                    }
                    else -> error("Aura rejected an unsupported action: ${action.tool}.")
                }
                AgentToolResultEnvelope.success(action.tool, value)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (action.tool in setOf("open_ai_erase", "open_tone_editor", "open_video_editor")) {
                    agentViewModel.failEditJob(action.id, error.message ?: "The editor couldn't be opened.")
                }
                AgentToolResultEnvelope.failure(error.message ?: "The action failed.")
            }
            results += action.tool to result
        }
        agentViewModel.provideToolResults(results, originalPrompt)
    }

    exportProgress?.let { progress ->
        ExportProgressSheet(
            percent = progress.percent,
            errorMessage = progress.errorMessage,
            onDismiss = viewModel::dismissExportProgress,
            operationLabel = progress.operationLabel,
            successLabel = progress.successLabel,
        )
    }

    if (pendingWebSearchQuery != null) {
        val query = pendingWebSearchQuery.orEmpty()
        val validationError = WebSearchPolicy.validationError(query, webSearchPrivateValues)
        AlertDialog(
            onDismissRequest = {
                pendingWebSearchQuery = null
                webSearchError = null
            },
            title = { Text("Open an external web search?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Aura will open your browser and send only the exact text below to the search provider. Your photos and gallery files will not be attached.")
                    Text(query, color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 11.sp)
                    validationError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                    webSearchError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = validationError == null,
                    onClick = {
                        val approvedQuery = pendingWebSearchQuery ?: return@TextButton
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://www.google.com/search?q=" + Uri.encode(approvedQuery)),
                                ),
                            )
                        }.onSuccess {
                            pendingWebSearchQuery = null
                            webSearchError = null
                        }.onFailure {
                            Timber.w(it, "Unable to open approved Aura web search")
                            webSearchError = "No browser could open this search. No search was sent."
                        }
                    },
                ) { Text("Open browser search") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingWebSearchQuery = null
                    webSearchError = null
                }) { Text("Cancel") }
            },
        )
    }

    if (pendingTrashItems != null) {
        val pendingItems = pendingTrashItems.orEmpty()
        val systemTrashCount = MediaStoreTrashPolicy.classify(pendingItems, Build.VERSION.SDK_INT)
            .systemManagedContentUris.size
        AlertDialog(
            onDismissRequest = { pendingTrashItems = null },
            title = { Text("Move to Recently Deleted?") },
            text = {
                Text(
                    if (systemTrashCount > 0) {
                        "Android will ask for approval to move $systemTrashCount shared-media item(s) to system trash. Photo Picker items and unsupported Android versions are hidden only inside Aura."
                    } else {
                        "This hides the selected item(s) from Aura only. The original files remain in their device folders and other apps may still show them."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val itemsToMove = pendingTrashItems.orEmpty()
                    pendingTrashItems = null
                    selected = emptySet()
                    viewing = null
                    coroutineScope.launch { moveItemsToTrash(itemsToMove) }
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { pendingTrashItems = null }) { Text("Cancel") } },
        )
    }

    if (pendingAgentNavigationScreen != null) {
        val requestedScreen = pendingAgentNavigationScreen.orEmpty()
        AlertDialog(
            onDismissRequest = { pendingAgentNavigationScreen = null },
            title = { Text("Leave the current media screen?") },
            text = {
                Text("Aura is ready to open '$requestedScreen'. Leaving now closes the current viewer/editor. Any unsaved edits will be discarded; the original media stays unchanged.")
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = pendingAgentNavigationScreen ?: return@TextButton
                    pendingAgentNavigationScreen = null
                    aiEraseViewModel.cancelProcessing()
                    videoEditorViewModel.cancelProcessing()
                    viewing = null
                    editing = null
                    videoEditing = null
                    aiErasing = null
                    activeAlbum = null
                    showRecentlyDeleted = false
                    pendingTrashItems = null
                    val result = applyAgentNavigation(target)
                    agentViewModel.addSystemMessage("Navigation confirmed. $result")
                }) { Text("LEAVE AND OPEN") }
            },
            dismissButton = {
                TextButton(onClick = { pendingAgentNavigationScreen = null }) { Text("STAY HERE") }
            },
        )
    }

    if (videoEditing != null) {
        BackHandler {
            videoEditorViewModel.cancelProcessing()
            agentViewModel.cancelEditJob(activeAgentEditJobId)
            activeAgentEditJobId = null
            videoEditorViewModel.bindAgentEditJob(null)
            videoEditing = null
        }
        ScreenErrorBoundary(
            screenName = "Video editor",
            onRetry = {
                videoEditorViewModel.cancelProcessing()
                agentViewModel.cancelEditJob(activeAgentEditJobId)
                activeAgentEditJobId = null
                videoEditorViewModel.bindAgentEditJob(null)
                videoEditing = null
            },
        ) {
            VideoEditorScreen(
                item = videoEditing!!,
                viewModel = videoEditorViewModel,
                onBack = {
                    videoEditorViewModel.cancelProcessing()
                    agentViewModel.cancelEditJob(activeAgentEditJobId)
                    activeAgentEditJobId = null
                    videoEditorViewModel.bindAgentEditJob(null)
                    videoEditing = null
                },
                onSaved = { uri ->
                    agentViewModel.commitEditJob(activeAgentEditJobId, uri)
                    activeAgentEditJobId = null
                    videoEditorViewModel.bindAgentEditJob(null)
                    openSavedVideo(uri, "Video edit")
                },
            )
        }
        return
    }

    if (aiErasing != null) {
        BackHandler {
            aiEraseViewModel.cancelProcessing()
            agentViewModel.cancelEditJob(activeAgentEditJobId)
            activeAgentEditJobId = null
            aiEraseViewModel.bindAgentEditJob(null)
            aiErasing = null
        }
        ScreenErrorBoundary(
            screenName = "AI Erase",
            onRetry = {
                aiEraseViewModel.cancelProcessing()
                agentViewModel.cancelEditJob(activeAgentEditJobId)
                activeAgentEditJobId = null
                aiEraseViewModel.bindAgentEditJob(null)
                aiErasing = null
            },
        ) {
            AiEraseScreen(
                item = aiErasing!!,
                modelReady = agentState.isInpaintingModelReady,
                modelSupported = agentState.inpaintDownload.status != "Unsupported",
                modelCompatibilityMessage = agentState.inpaintDownload.error,
                viewModel = aiEraseViewModel,
                requestPrompt = aiErasePrompt,
                onBack = {
                    aiEraseViewModel.cancelProcessing()
                    agentViewModel.cancelEditJob(activeAgentEditJobId)
                    activeAgentEditJobId = null
                    aiEraseViewModel.bindAgentEditJob(null)
                    aiErasing = null
                },
                onDownloadModel = agentViewModel::downloadInpaintingModel,
                onSaved = { uri ->
                    agentViewModel.commitEditJob(activeAgentEditJobId, uri)
                    activeAgentEditJobId = null
                    aiEraseViewModel.bindAgentEditJob(null)
                    openSavedVersion(uri, "AI Erase")
                },
            )
        }
        return
    }

    if (editing != null) {
        BackHandler {
            agentViewModel.cancelEditJob(activeAgentEditJobId)
            activeAgentEditJobId = null
            editing = null
        }
        ScreenErrorBoundary(
            screenName = "Editor",
            onRetry = {
                agentViewModel.cancelEditJob(activeAgentEditJobId)
                activeAgentEditJobId = null
                editing = null
            },
        ) {
            AuraEditorScreen(
                item = editing!!,
                editHistory = editorHistory,
                isExporting = exportProgress?.isExporting == true,
                onBack = {
                    agentViewModel.cancelEditJob(activeAgentEditJobId)
                    activeAgentEditJobId = null
                    editing = null
                },
                onSavePreset = { name, params -> viewModel.saveEditPreset(editing!!.contentUri, name, params) },
                onApplyPreset = { preset -> viewModel.applyEditPreset(preset.id) },
                onBranchPreset = { preset, name -> viewModel.branchEditPreset(preset.id, name) },
                onDeletePreset = viewModel::deleteEditPreset,
                onResetHistory = { viewModel.resetEditHistory(editing!!.contentUri) },
                onSaveCopy = { matrix, params, rotation, cropRatio, freeformRect ->
                    viewModel.exportEditedCopy(
                        item = editing!!,
                        matrixValues = matrix.values,
                        params = params,
                        rotationDegrees = rotation,
                        cropAspectRatio = cropRatio,
                        cropNormalizedRect = freeformRect,
                        onSaved = { uri ->
                            agentViewModel.commitEditJob(
                                activeAgentEditJobId,
                                uri,
                                markPreviewReadyBeforeCommit = true,
                            )
                            activeAgentEditJobId = null
                            openSavedVersion(uri, "Photo edit")
                        },
                    )
                },
                agentState = agentState,
                onAgentSendMessage = { prompt ->
                    val media = editing
                    if (media != null) agentContextMedia = media
                    agentViewModel.sendMessage(prompt, media)
                },
                onAgentStopResponse = agentViewModel::stopGeneration,
                onDownloadAgentModel = agentViewModel::downloadTextModel,
                onLoadAgentModel = agentViewModel::loadModelNow,
                onApproveAgentActions = {
                    agentViewModel.approvePendingActions { actions ->
                        coroutineScope.launch { executeAgentActions(actions) }
                    }
                },
                onDismissAgentActions = agentViewModel::dismissPendingActions,
                onStartAiErase = { prompt ->
                    aiErasePrompt = prompt
                    aiErasing = editing
                },
            )
        }
        return
    }

    if (viewing != null) {
        BackHandler { viewing = null }
        val sourceItems = if (viewing!!.isTrashed) visibleTrashedItems else visibleItems
        val orderedViewerItems = remember(sourceItems) { sourceItems.sortedByDescending(MediaItem::dateTakenEpochMillis) }
        val foundIndex = orderedViewerItems.indexOfFirst { it.contentUri == viewing!!.contentUri }
        val viewerItems = if (foundIndex >= 0) orderedViewerItems else listOf(viewing!!)
        val viewerIndex = foundIndex.takeIf { it >= 0 } ?: 0
        val activeItem = viewerItems[viewerIndex]
        ScreenErrorBoundary(screenName = "Media viewer", onRetry = { viewing = null }) {
            MediaViewerScreen(
                item = activeItem,
                onBack = { viewing = null; showMediaInfoInitially = false },
                onShare = { shareMedia(context, listOf(activeItem)) },
                onFavorite = { viewModel.toggleFavorite(activeItem.contentUri) },
                onEdit = { editing = activeItem },
                onEditVideo = { videoEditing = activeItem; viewing = null },
                onDelete = { pendingTrashItems = listOf(activeItem) },
                onAskAura = {
                    agentContextMedia = activeItem
                    destination = Destination.AGENT
                    viewing = null
                },
                versions = viewerVersions,
                isRestoringVersion = exportProgress?.isExporting == true,
                onRestoreVersion = { version ->
                    viewModel.restoreMediaVersion(activeItem, version) { uri ->
                        openSavedVersion(uri, "Version restore")
                    }
                },
                itemPosition = viewerIndex + 1,
                itemCount = viewerItems.size,
                initialShowDetails = showMediaInfoInitially,
                canNavigatePrevious = viewerIndex > 0,
                canNavigateNext = viewerIndex < viewerItems.lastIndex,
                onNavigatePrevious = {
                    showMediaInfoInitially = false
                    MediaViewerNavigation.targetIndex(viewerIndex, viewerItems.size, -1)?.let { viewing = viewerItems[it] }
                },
                onNavigateNext = {
                    showMediaInfoInitially = false
                    MediaViewerNavigation.targetIndex(viewerIndex, viewerItems.size, 1)?.let { viewing = viewerItems[it] }
                },
            )
        }
        return
    }

    if (showRecentlyDeleted) {
        BackHandler { showRecentlyDeleted = false }
        ScreenErrorBoundary(screenName = "Recently deleted", onRetry = { showRecentlyDeleted = false }) {
            RecentlyDeletedScreen(
            items = visibleTrashedItems,
            onBack = { showRecentlyDeleted = false },
            onRestore = { item -> coroutineScope.launch { restoreItemsFromTrash(listOf(item)) } },
            onOpen = { viewing = it },
            )
        }
        return
    }

    if (activeAlbum != null) {
        BackHandler { activeAlbum = null }
        ScreenErrorBoundary(screenName = "Album detail", onRetry = { activeAlbum = null }) {
            AlbumDetailScreen(
                album = activeAlbum!!,
                allMediaItems = visibleItems,
                onBack = { activeAlbum = null },
                onOpen = { viewing = it },
                onRenameCustomAlbum = viewModel::renameCustomAlbum,
                onDeleteCustomAlbum = { albumId ->
                    viewModel.deleteCustomAlbum(albumId)
                    activeAlbum = null
                },
                onReplaceCustomAlbumMedia = viewModel::replaceCustomAlbumMedia,
            )
        }
        return
    }

    BackHandler(enabled = destination != Destination.PHOTOS) {
        GalleryDestinationNavigation.backTarget(destination, agentReturnDestination)?.let { destination = it }
    }

    Scaffold(containerColor = AuraTokens.Void) { contentPadding ->
        Box(Modifier.fillMaxSize().background(AuraTokens.Void).padding(contentPadding)) {
            when (destination) {
                Destination.PHOTOS -> ScreenErrorBoundary(screenName = "Library", onRetry = viewModel::refresh) {
                    LibraryScreen(
                    gridState = photosGridState,
                    items = visibleItems,
                    access = access,
                    accessPermanentlyDenied = permissionPermanentlyDenied,
                    refreshing = refreshing,
                    error = error,
                    selectedUris = selected,
                    filter = filter,
                    onRefresh = viewModel::refresh,
                    onFilter = { filter = it },
                    onOpenViewer = { showMediaInfoInitially = false; viewing = it },
                    onToggleSelected = { item ->
                        selected = toggleMediaSelection(selected, item.contentUri)
                    },
                    onShareSelected = { shareMedia(context, it); selected = emptySet() },
                    onFavoriteSelected = {
                        it.forEach { item -> if (!item.isFavorite) viewModel.toggleFavorite(item.contentUri) }
                        selected = emptySet()
                    },
                    onDeleteSelected = { pendingTrashItems = it },
                    onChooseMedia = chooseMedia,
                    onRequestAccess = requestAccess,
                    onDismissError = viewModel::clearError,
                    onMore = { moreOpen = true },
                    )
                }
                Destination.ALBUMS -> ScreenErrorBoundary(screenName = "Albums", errorMessage = error, onRetry = viewModel::refresh, onDismissError = viewModel::clearError) {
                    AlbumsScreen(
                    items = visibleItems,
                    customAlbums = visibleCustomAlbums,
                    onCreateCustomAlbum = viewModel::createCustomAlbum,
                    onOpenAlbum = { activeAlbum = it },
                    onRecentlyDeleted = { showRecentlyDeleted = true },
                    deletedCount = visibleTrashedItems.size,
                    onMore = { moreOpen = true },
                    onOpenGenerationIntelligence = { destination = Destination.GENERATION },
                    )
                }
                Destination.EXPLORE -> ScreenErrorBoundary(screenName = "Explore", errorMessage = error, onRetry = viewModel::refresh, onDismissError = viewModel::clearError) {
                    AuraExploreScreen(
                        mediaCount = visibleItems.size,
                        peopleCount = visibleSavedPeople.size,
                        aiSetCount = visibleSavedAiSets.size,
                        deletedCount = visibleTrashedItems.size,
                        hasPhotos = visibleItems.any { !it.isVideo },
                        onAgent = { openAgent() },
                        onMore = { moreOpen = true },
                        onPeople = { destination = Destination.PEOPLE },
                        onAiSets = { destination = Destination.AI_SETS },
                        onGeneration = { destination = Destination.GENERATION },
                        onImageStudio = { destination = Destination.IMAGE_STUDIO },
                        onOptimize = { destination = Destination.OPTIMIZE },
                        onContinuationShots = {
                            showContinuationShotReview = true
                            findingContinuationShots = true
                            continuationShotError = null
                            coroutineScope.launch {
                                val permittedPhotoUris = visibleItems.filterNot(MediaItem::isVideo)
                                    .map(MediaItem::contentUri).toSet()
                                runCatching { viewModel.findContinuationShotSuggestions() }
                                    .onSuccess { sequences ->
                                        continuationShotSuggestions = sequences.mapNotNull { sequence ->
                                            val permittedUris = sequence.contentUris.filter(permittedPhotoUris::contains).distinct()
                                            sequence.copy(contentUris = permittedUris).takeIf { permittedUris.size >= 2 }
                                        }
                                    }
                                    .onFailure { continuationShotError = it.message ?: "Aura couldn't analyze continuation shots." }
                                findingContinuationShots = false
                            }
                        },
                        onAiEraseLatest = {
                            visibleItems.filter { !it.isVideo }.maxByOrNull(MediaItem::dateTakenEpochMillis)?.let { target ->
                                aiErasePrompt = "Remove the selected object, text or watermark from this photo."
                                aiErasing = target
                                editing = null
                                viewing = null
                            }
                        },
                        onEditLatest = {
                            visibleItems.filter { !it.isVideo }.maxByOrNull(MediaItem::dateTakenEpochMillis)?.let { target ->
                                editing = target
                                aiErasing = null
                                viewing = null
                            }
                        },
                        onRecentlyDeleted = { showRecentlyDeleted = true },
                        onSettings = { destination = Destination.SETTINGS },
                    )
                }
                Destination.AGENT -> ScreenErrorBoundary(screenName = "Aura Agent", onRetry = { destination = agentReturnDestination }) {
                    LocalAgentScreen(
                        state = agentState,
                        itemCount = visibleItems.size,
                        availableMedia = visibleItems,
                        activeMedia = agentContextMedia,
                        onBack = { destination = agentReturnDestination },
                        onClearMediaContext = { agentContextMedia = null },
                        hasMediaAccess = access != MediaAccessLevel.DENIED,
                        recognitionRunning = recognitionProgress.isRunning,
                        duplicateScanRunning = duplicateReviewState.isScanning,
                        onSendMessage = { prompt, media, attachments ->
                            val contextMedia = media ?: attachments.singleOrNull()
                            agentContextMedia = contextMedia
                            agentViewModel.sendMessage(prompt, contextMedia, attachments)
                        },
                        onStopResponse = agentViewModel::stopGeneration,
                        onClearHistory = agentViewModel::clearChatHistory,
                        onDownloadTextModel = agentViewModel::downloadTextModel,
                        onLoadTextModel = agentViewModel::loadModelNow,
                        onUnloadTextModel = agentViewModel::unloadModel,
                        onAgentExit = agentViewModel::suspendModelForNavigation,
                        onDownloadInpaintingModel = agentViewModel::downloadInpaintingModel,
                        onImportSkill = agentViewModel::importSkill,
                        onApproveActions = {
                            agentViewModel.approvePendingActions { actions ->
                                coroutineScope.launch { executeAgentActions(actions) }
                            }
                        },
                        onDismissActions = agentViewModel::dismissPendingActions,
                        onOpenEditResult = { job ->
                            val uri = job.committedVersionContentUri ?: return@LocalAgentScreen
                            val mime = context.contentResolver.getType(Uri.parse(uri)).orEmpty()
                            if (mime.startsWith("video/") || uri.contains("/video/")) {
                                openSavedVideo(uri, "Agent edit")
                            } else {
                                openSavedVersion(uri, "Agent edit")
                            }
                        },
                        onShareEditResult = { job ->
                            val uri = job.committedVersionContentUri?.let(Uri::parse)
                            if (uri != null) {
                                val mime = context.contentResolver.getType(uri)
                                    ?: if (uri.toString().contains("/video/")) "video/mp4" else "image/jpeg"
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = mime
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    clipData = android.content.ClipData.newUri(context.contentResolver, "Aura edited media", uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share edited copy")) }
                                    .onFailure { error -> Timber.w(error, "Unable to share saved Agent edit") }
                            }
                        },
                        onRetryEditJob = { job ->
                            val attachmentUris = AgentAttachmentPolicy.decodeUris(job.attachmentUrisJson)
                            val retryMedia = attachmentUris.mapNotNull { uri ->
                                visibleItems.firstOrNull { it.contentUri == uri }
                            }
                            val plannedSource = runCatching {
                                org.json.JSONObject(job.planJson ?: "{}").optString("sourceContentUri")
                            }.getOrNull()
                            val contextMedia = visibleItems.firstOrNull { it.contentUri == plannedSource }
                                ?: retryMedia.firstOrNull()
                            if (contextMedia == null && retryMedia.isEmpty()) {
                                agentViewModel.addSystemMessage("The media for this edit is no longer accessible. Open it from the gallery, then try again.")
                            } else {
                                agentContextMedia = contextMedia
                                agentViewModel.sendMessage(job.requestText, contextMedia, retryMedia)
                            }
                        },
                    )
                }
                Destination.PEOPLE -> ScreenErrorBoundary(screenName = "People", onRetry = { viewModel.analyzeLibrary(visibleItems) }) {
                    PeopleScreen(
                    items = visibleItems,
                    faces = visibleDetectedFaces,
                    clusters = visiblePersonClusters,
                    sceneClusters = visibleSceneClusters,
                    savedPeople = visibleSavedPeople,
                    onBack = { destination = Destination.EXPLORE },
                    progress = recognitionProgress,
                    onAnalyze = { viewModel.analyzeLibrary(visibleItems) },
                    onOpenMedia = { viewing = it },
                    onSavePerson = viewModel::savePerson,
                    onRenamePerson = viewModel::renamePerson,
                    onMergePersons = viewModel::mergePersons,
                    onSplitPerson = viewModel::splitPerson,
                    onDeletePerson = viewModel::deletePerson,
                    )
                }
                Destination.GENERATION -> ScreenErrorBoundary(screenName = "Generation Intelligence", onRetry = viewModel::refresh) {
                    GenerationIntelligenceScreen(
                        viewModel = generationViewModel,
                        items = visibleItems,
                        onBack = { destination = Destination.EXPLORE },
                        onOpenPeople = { destination = Destination.PEOPLE },
                        onOpenAiSets = { destination = Destination.AI_SETS },
                        isLibraryComplete = access == MediaAccessLevel.FULL,
                    )
                }
                Destination.IMAGE_STUDIO -> ScreenErrorBoundary(screenName = "Image Studio", onRetry = viewModel::refresh) {
                    ImageStudioScreen(
                        viewModel = imageStudioViewModel,
                        onBack = { destination = Destination.EXPLORE },
                        onSaved = viewModel::refresh,
                        onOpenGallery = {
                            destination = Destination.PHOTOS
                            filter = LibraryFilter.ALL
                        },
                    )
                }
                Destination.AI_SETS -> ScreenErrorBoundary(screenName = "AI Sets", onRetry = viewModel::refresh) {
                    AiSetsScreen(
                    items = visibleItems,
                    clusters = visibleSceneClusters,
                    savedAiSets = visibleSavedAiSets,
                    onBack = { destination = Destination.EXPLORE },
                    progress = recognitionProgress,
                    error = error,
                    onAnalyze = { viewModel.analyzeLibrary(visibleItems) },
                    onSaveAiSet = viewModel::saveAiSet,
                    onRenameAiSet = viewModel::renameAiSet,
                    onMergeAiSets = viewModel::mergeAiSets,
                    onRemoveMember = viewModel::removeMediaFromAiSet,
                    onDeleteAiSet = viewModel::deleteAiSet,
                    onDismissError = viewModel::clearError,
                    )
                }
                Destination.OPTIMIZE -> ScreenErrorBoundary(screenName = "Duplicate review", errorMessage = error, onRetry = viewModel::refresh, onDismissError = viewModel::clearError) {
                    DuplicateReviewScreen(
                        state = duplicateReviewState,
                        onBack = { destination = Destination.EXPLORE },
                        onScanExact = { viewModel.scanExactDuplicates(latestVisibleUris) },
                        onScanSimilar = { viewModel.scanSimilarPhotos(latestVisibleUris) },
                        onDeleteCopies = { uris ->
                            val requested = uris.distinct()
                            if (requested.any { it !in latestVisibleUris }) {
                                Toast.makeText(context, "Media access changed. Rescan duplicates before deleting.", Toast.LENGTH_LONG).show()
                                viewModel.refresh()
                            } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                            ) {
                                pendingLegacyDeleteUris = requested
                                legacyDeletePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            } else {
                                coroutineScope.launch { performDuplicateDelete(requested) }
                            }
                        },
                    )
                }
                Destination.SETTINGS -> ScreenErrorBoundary(screenName = "Settings", errorMessage = error, onRetry = viewModel::refresh, onDismissError = viewModel::clearError) {
                    SettingsScreen(context, visibleItems, onBack = { destination = Destination.EXPLORE })
                }
            }
            // One direct Agent entry point is available across gallery destinations.
            // The Agent itself owns editing actions; selection is carried into its context.
            if (destination != Destination.AGENT) {
                FloatingAgentActions(
                    state = agentState,
                    onOpenAgent = { openAgent(agentShortcutMedia) },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                )
            }
        }
    }

    if (showContinuationShotReview) {
        ContinuationShotReviewDialog(
            suggestions = continuationShotSuggestions,
            items = visibleItems,
            isFinding = findingContinuationShots,
            error = continuationShotError,
            onDismiss = { showContinuationShotReview = false },
            onSave = { name, uris ->
                if (latestAccess == MediaAccessLevel.DENIED) error("Grant Aura media access again before saving continuation shots.")
                val currentlyPermittedUris = latestVisibleItems.filterNot(MediaItem::isVideo)
                    .map(MediaItem::contentUri).toSet()
                viewModel.saveAiSetAndAwait(name, uris, currentlyPermittedUris)
            },
        )
    }


    if (moreOpen) {
        ModalBottomSheet(
            onDismissRequest = { moreOpen = false },
            containerColor = AuraTokens.Surface1,
            contentColor = AuraTokens.Paper,
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(
                    "AURA  /  NAVIGATION",
                    Modifier.padding(horizontal = 22.dp),
                    color = AuraTokens.PaperFaint,
                    fontFamily = JetBrainsMono,
                    fontSize = 10.sp,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    "Aura",
                    Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                    color = AuraTokens.Paper,
                    fontFamily = InstrumentSerif,
                    fontSize = 28.sp,
                )
                Spacer(Modifier.height(4.dp))
                SheetNavigationRow(stringResource(R.string.nav_photos), stringResource(R.string.nav_photos_subtitle), Icons.Outlined.GridView, selected = destination == Destination.PHOTOS) {
                    destination = Destination.PHOTOS
                    selected = emptySet()
                    moreOpen = false
                }
                SheetNavigationRow(stringResource(R.string.nav_albums), stringResource(R.string.nav_albums_subtitle), Icons.Outlined.Folder, selected = destination == Destination.ALBUMS) {
                    destination = Destination.ALBUMS
                    selected = emptySet()
                    moreOpen = false
                }
                SheetNavigationRow(stringResource(R.string.nav_explore), stringResource(R.string.nav_explore_subtitle), Icons.Outlined.Explore, selected = destination == Destination.EXPLORE) {
                    destination = Destination.EXPLORE
                    moreOpen = false
                }
                SheetNavigationRow(stringResource(R.string.nav_agent), stringResource(R.string.nav_agent_subtitle), Icons.Outlined.AutoAwesome, selected = destination == Destination.AGENT) {
                    moreOpen = false
                    openAgent(agentContextMedia ?: agentShortcutMedia)
                }
                SheetNavigationRow(stringResource(R.string.nav_people), stringResource(R.string.nav_people_subtitle), Icons.Outlined.PeopleOutline, selected = destination == Destination.PEOPLE) {
                    destination = Destination.PEOPLE
                    moreOpen = false
                }
                SheetNavigationRow(stringResource(R.string.nav_ai_sets), stringResource(R.string.nav_ai_sets_subtitle), Icons.Outlined.FolderSpecial, selected = destination == Destination.AI_SETS) {
                    destination = Destination.AI_SETS
                    moreOpen = false
                }
                SheetNavigationRow(stringResource(R.string.nav_generation), stringResource(R.string.nav_generation_subtitle), Icons.Outlined.CollectionsBookmark, selected = destination == Destination.GENERATION) {
                    destination = Destination.GENERATION
                    moreOpen = false
                }
                SheetNavigationRow(stringResource(R.string.nav_image_studio), stringResource(R.string.nav_image_studio_subtitle), Icons.Outlined.AutoFixHigh, selected = destination == Destination.IMAGE_STUDIO) {
                    destination = Destination.IMAGE_STUDIO
                    moreOpen = false
                }
                SheetNavigationRow(stringResource(R.string.nav_optimize), stringResource(R.string.nav_optimize_subtitle), Icons.Outlined.Tune, selected = destination == Destination.OPTIMIZE) {
                    destination = Destination.OPTIMIZE
                    moreOpen = false
                }
                SheetNavigationRow(stringResource(R.string.nav_recently_deleted), stringResource(R.string.nav_recently_deleted_subtitle), Icons.Outlined.DeleteOutline, selected = showRecentlyDeleted) {
                    moreOpen = false
                    showRecentlyDeleted = true
                }
                SheetNavigationRow(stringResource(R.string.nav_settings), stringResource(R.string.nav_settings_subtitle), Icons.Outlined.Settings, selected = destination == Destination.SETTINGS) {
                    destination = Destination.SETTINGS
                    moreOpen = false
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}
