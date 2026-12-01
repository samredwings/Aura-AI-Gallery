package ai.sakana.aura.gallery.presentation

import android.content.Context
import android.net.Uri
import android.database.sqlite.SQLiteException
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Observer
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.lifecycle.viewModelScope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.agent.ShotCandidate
import ai.sakana.aura.gallery.domain.agent.ShotSequence
import ai.sakana.aura.gallery.domain.agent.ShotSequenceGrouper
import ai.sakana.aura.gallery.data.local.EditHistoryEntity
import ai.sakana.aura.gallery.data.local.MediaItemDao
import ai.sakana.aura.gallery.data.local.MediaVersionDao
import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import ai.sakana.aura.gallery.data.export.ExportOptions
import ai.sakana.aura.gallery.data.export.ExportSettingsStore
import ai.sakana.aura.gallery.data.export.MediaEditorExporter
import ai.sakana.aura.gallery.data.export.ToneEditVersionMetadata
import ai.sakana.aura.gallery.domain.editing.EditParams
import ai.sakana.aura.gallery.domain.repository.EditHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import ai.sakana.aura.gallery.domain.usecase.ImportPickedMediaUseCase
import ai.sakana.aura.gallery.domain.usecase.ObserveMediaUseCase
import ai.sakana.aura.gallery.domain.usecase.RefreshMediaStoreUseCase
import ai.sakana.aura.gallery.domain.usecase.ToggleFavoriteUseCase
import ai.sakana.aura.gallery.domain.usecase.ObserveTrashedMediaUseCase
import ai.sakana.aura.gallery.domain.usecase.MoveToTrashUseCase
import ai.sakana.aura.gallery.domain.usecase.RestoreFromTrashUseCase
import ai.sakana.aura.gallery.domain.usecase.ObserveSceneClustersUseCase
import ai.sakana.aura.gallery.domain.usecase.ObserveDetectedFacesUseCase
import ai.sakana.aura.gallery.domain.usecase.ObservePersonClustersUseCase
import ai.sakana.aura.gallery.domain.recognition.AiSet
import ai.sakana.aura.gallery.domain.usecase.ObserveAiSetsUseCase
import ai.sakana.aura.gallery.domain.usecase.SaveAiSetUseCase
import ai.sakana.aura.gallery.domain.usecase.RenameAiSetUseCase
import ai.sakana.aura.gallery.domain.usecase.MergeAiSetsUseCase
import ai.sakana.aura.gallery.domain.usecase.RemoveMediaFromAiSetUseCase
import ai.sakana.aura.gallery.domain.usecase.DeleteAiSetUseCase
import ai.sakana.aura.gallery.domain.recognition.SceneCluster
import ai.sakana.aura.gallery.domain.recognition.DetectedFace
import ai.sakana.aura.gallery.domain.recognition.PersonCluster
import ai.sakana.aura.gallery.domain.recognition.PersonClusterCandidate
import ai.sakana.aura.gallery.domain.usecase.ObserveSavedPeopleUseCase
import ai.sakana.aura.gallery.domain.usecase.SavePersonUseCase
import ai.sakana.aura.gallery.domain.usecase.RenamePersonUseCase
import ai.sakana.aura.gallery.domain.usecase.MergePersonsUseCase
import ai.sakana.aura.gallery.domain.usecase.SplitPersonUseCase
import ai.sakana.aura.gallery.domain.usecase.DeletePersonUseCase
import ai.sakana.aura.gallery.worker.RecognitionWorker
import ai.sakana.aura.gallery.data.deduplication.HashProgress
import ai.sakana.aura.gallery.domain.usecase.DetectExactDuplicatesUseCase
import ai.sakana.aura.gallery.domain.usecase.DetectSimilarPhotosUseCase
import ai.sakana.aura.gallery.ui.dedup.DuplicateReviewUiState
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import ai.sakana.aura.gallery.diagnostics.PerformanceMetrics
import ai.sakana.aura.gallery.diagnostics.GalleryErrorReporter

data class ExportProgressUiState(
    val percent: Int = 0,
    val isExporting: Boolean = true,
    val errorMessage: String? = null,
)

@HiltViewModel
class GalleryViewModel @Inject constructor(
    @ApplicationContext private val applicationContext: Context,
    private val mediaItemDao: MediaItemDao,
    private val mediaVersionDao: MediaVersionDao,
    observeMedia: ObserveMediaUseCase,
    private val refreshMediaStore: RefreshMediaStoreUseCase,
    private val importPickedMedia: ImportPickedMediaUseCase,
    private val toggleFavorite: ToggleFavoriteUseCase,
    observeTrashedMedia: ObserveTrashedMediaUseCase,
    private val moveToTrashUseCase: MoveToTrashUseCase,
    private val restoreFromTrash: RestoreFromTrashUseCase,
    observeSceneClusters: ObserveSceneClustersUseCase,
    observeDetectedFaces: ObserveDetectedFacesUseCase,
    observePersonClusters: ObservePersonClustersUseCase,
    observeSavedPeople: ObserveSavedPeopleUseCase,
    observeAiSets: ObserveAiSetsUseCase,
    private val savePersonUseCase: SavePersonUseCase,
    private val renamePersonUseCase: RenamePersonUseCase,
    private val mergePersonsUseCase: MergePersonsUseCase,
    private val splitPersonUseCase: SplitPersonUseCase,
    private val deletePersonUseCase: DeletePersonUseCase,
    private val detectExactDuplicates: DetectExactDuplicatesUseCase,
    private val detectSimilarPhotos: DetectSimilarPhotosUseCase,
    private val saveAiSet: SaveAiSetUseCase,
    private val renameAiSet: RenameAiSetUseCase,
    private val mergeAiSets: MergeAiSetsUseCase,
    private val removeMediaFromAiSet: RemoveMediaFromAiSetUseCase,
    private val deleteAiSet: DeleteAiSetUseCase,
    private val galleryErrorReporter: GalleryErrorReporter,
    private val editHistoryRepository: EditHistoryRepository,
) : ViewModel() {
    val sceneClusters: StateFlow<List<SceneCluster>> = observeSceneClusters().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )
    val aiSets: StateFlow<List<AiSet>> = observeAiSets().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )
    val detectedFaces: StateFlow<List<DetectedFace>> = observeDetectedFaces().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val personClusters: StateFlow<List<PersonCluster>> = observePersonClusters().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )
    val savedPeople: StateFlow<List<PersonClusterCandidate>> = observeSavedPeople().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )
    val trashedItems = observeTrashedMedia().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )
    val mediaItems = observeMedia().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _exportProgress = MutableStateFlow<ExportProgressUiState?>(null)
    val exportProgress: StateFlow<ExportProgressUiState?> = _exportProgress.asStateFlow()
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _recognitionProgress = MutableStateFlow(RecognitionProgress())
    val recognitionProgress: StateFlow<RecognitionProgress> = _recognitionProgress.asStateFlow()

    private val _duplicateReviewState = MutableStateFlow(DuplicateReviewUiState())
    val duplicateReviewState: StateFlow<DuplicateReviewUiState> = _duplicateReviewState.asStateFlow()

    private val refreshRequestCoalescer = RefreshRequestCoalescer()
    private var refreshJob: Job? = null
    private var hasCompletedMediaStoreScan = false
    private val recognitionWorkManager = WorkManager.getInstance(applicationContext)
    private val recognitionWorkObserver = Observer<List<WorkInfo>> { workInfos ->
        val work = workInfos?.firstOrNull()
        if (work == null) {
            if (!_recognitionProgress.value.isRunning) _recognitionProgress.value = RecognitionProgress()
            return@Observer
        }
        val done = work.progress.getInt(
            RecognitionWorker.KEY_COMPLETED,
            work.outputData.getInt(RecognitionWorker.KEY_COMPLETED, 0),
        )
        val total = work.progress.getInt(
            RecognitionWorker.KEY_TOTAL,
            work.outputData.getInt(RecognitionWorker.KEY_TOTAL, _recognitionProgress.value.total),
        )
        when (work.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED, WorkInfo.State.RUNNING -> {
                _recognitionProgress.value = RecognitionProgress(
                    completed = done,
                    total = total,
                    isRunning = true,
                )
            }
            WorkInfo.State.SUCCEEDED, WorkInfo.State.FAILED -> {
                val data = work.outputData
                _recognitionProgress.value = RecognitionProgress(
                    completed = data.getInt(RecognitionWorker.KEY_COMPLETED, done),
                    total = data.getInt(RecognitionWorker.KEY_TOTAL, total),
                    processed = data.getInt(RecognitionWorker.KEY_PROCESSED, 0),
                    alreadyAnalyzed = data.getInt(RecognitionWorker.KEY_CACHED, 0),
                    failed = data.getInt(RecognitionWorker.KEY_FAILED, 0),
                    skipped = data.getInt(RecognitionWorker.KEY_SKIPPED, 0),
