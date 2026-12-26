package ai.sakana.aura.gallery.presentation

import android.content.Context
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import ai.sakana.aura.gallery.data.agent.AgentModelCatalog
import ai.sakana.aura.gallery.data.agent.AgentCustomModelManifest
import ai.sakana.aura.gallery.data.agent.ColabBridgeClient
import ai.sakana.aura.gallery.data.agent.ColabHealthPolicy
import ai.sakana.aura.gallery.data.agent.ColabEndpointRules
import ai.sakana.aura.gallery.data.agent.ColabBridgeCredentialStore
import ai.sakana.aura.gallery.data.agent.AgentModelManager
import ai.sakana.aura.gallery.data.agent.AgentModelUnloadPolicy
import ai.sakana.aura.gallery.data.agent.AgentModelUnloadReason
import ai.sakana.aura.gallery.data.agent.AgentModelDownloadWorker
import ai.sakana.aura.gallery.data.agent.AgentConversationGateway
import ai.sakana.aura.gallery.data.agent.AgentConversationOrchestrator
import ai.sakana.aura.gallery.data.agent.AgentConversationRuntime
import ai.sakana.aura.gallery.data.agent.AgentConversationTurn
import ai.sakana.aura.gallery.data.agent.AgentMemoryTrimPolicy
import ai.sakana.aura.gallery.data.agent.AgentNativeToolResponseMismatchException
import ai.sakana.aura.gallery.data.agent.AgentPreferencesStore
import ai.sakana.aura.gallery.diagnostics.PerformanceMetrics
import ai.sakana.aura.gallery.data.local.AgentSkillDao
import ai.sakana.aura.gallery.data.local.AgentMemoryDao
import ai.sakana.aura.gallery.data.local.AgentMemoryEntity
import ai.sakana.aura.gallery.data.local.AgentSkillEntity
import ai.sakana.aura.gallery.data.local.AgentMessageDao
import ai.sakana.aura.gallery.data.local.AgentMessageEntity
import ai.sakana.aura.gallery.data.local.AgentPendingActionDao
import ai.sakana.aura.gallery.data.local.AgentPendingActionEntity
import ai.sakana.aura.gallery.data.local.AgentEditJobEntity
import ai.sakana.aura.gallery.data.local.AgentEditJobRepository
import ai.sakana.aura.gallery.data.operation.OperationJob
import ai.sakana.aura.gallery.data.operation.AgentActionStep
import ai.sakana.aura.gallery.data.operation.OperationJobStore
import ai.sakana.aura.gallery.domain.agent.AgentSkillParser
import ai.sakana.aura.gallery.domain.agent.AgentMemoryPolicy
import ai.sakana.aura.gallery.domain.agent.AgentConversationBudgetPolicy
import ai.sakana.aura.gallery.domain.agent.AgentResponseStyle
import ai.sakana.aura.gallery.domain.agent.AgentResponseTruthPolicy
import ai.sakana.aura.gallery.domain.agent.AgentLocalCommandRouter
import ai.sakana.aura.gallery.domain.agent.AgentAttachmentPolicy
import ai.sakana.aura.gallery.domain.agent.AgentVideoMediaContextPolicy
import ai.sakana.aura.gallery.domain.agent.AgentMessageStreamDecoder
import ai.sakana.aura.gallery.domain.agent.AgentSystemPrompt
import ai.sakana.aura.gallery.domain.agent.AgentTaskPlanValidation
import ai.sakana.aura.gallery.domain.agent.AgentTaskPlanValidator
import ai.sakana.aura.gallery.domain.agent.AgentTaskStepDraft
import ai.sakana.aura.gallery.domain.model.MediaItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import timber.log.Timber
import okhttp3.Call
import java.util.concurrent.Executors
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject
import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel

private const val MAX_RESTORED_AGENT_MESSAGES = 100
private val AGENT_EDIT_TOOL_NAMES = setOf("open_ai_erase", "open_tone_editor", "open_video_editor")
private const val MAX_STORED_AGENT_MESSAGES = 500
private val nextEphemeralAgentMessageId = AtomicLong(-1L)
private const val AGENT_WELCOME_MESSAGE = "Hi, I’m Aura. The Qwen chat model powers private on-device conversations and gallery actions. Object, text and watermark removal uses the separate LaMa image model in AI Erase; it works with a reviewed mask and saves a new copy."
data class AgentChatEntry(
    val fromUser: Boolean,
    val text: String,
    val id: Long = nextEphemeralAgentMessageId.getAndDecrement(),
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val attachmentUris: List<String> = emptyList(),
)

internal fun AgentMessageEntity.toAgentChatEntry(): AgentChatEntry = AgentChatEntry(
    id = id,
    fromUser = fromUser,
    text = text,
    createdAtEpochMillis = createdAtEpochMillis,
    attachmentUris = AgentAttachmentPolicy.decodeUris(attachmentUrisJson),
)
data class PendingAgentAction(
    val id: String,
    val tool: String,
    val arguments: Map<String, String>,
    val originalUserPrompt: String,
)
data class AgentDownloadState(val status: String = "Not downloaded", val progress: Int = 0, val error: String? = null)
data class LocalAgentUiState(
    val messages: List<AgentChatEntry> = listOf(
        AgentChatEntry(false, AGENT_WELCOME_MESSAGE),
    ),
    val isModelReady: Boolean = false,
    val isLoadingModel: Boolean = false,
    val isThinking: Boolean = false,
    val isGeneratingResponse: Boolean = false,
    val streamingMessage: String? = null,
    val isRetrying: Boolean = false,
    val modelError: String? = null,
    val llmDownload: AgentDownloadState = AgentDownloadState(),
    val inpaintDownload: AgentDownloadState = AgentDownloadState(),
    val isInpaintingModelReady: Boolean = false,
    val pendingActions: List<PendingAgentAction> = emptyList(),
    val isProcessingPendingActions: Boolean = false,
    val editJobs: List<AgentEditJobEntity> = emptyList(),
    val operationJobs: List<OperationJob> = emptyList(),
    val installedSkills: Int = 0,
    val agentSkills: List<AgentSkillEntity> = emptyList(),
    val memories: List<AgentMemoryEntity> = emptyList(),
    val memoryEnabled: Boolean = false,
    val responseStyle: AgentResponseStyle = AgentResponseStyle.BALANCED,
    val agentSettingsError: String? = null,
    val idleUnloadSeconds: Int = 90,
    val selectedModelName: String = AgentModelCatalog.LOCAL_LLM.displayName,
    val selectedModelSizeBytes: Long = 0L,
    val selectedModelIsCustom: Boolean = false,
    val selectedModelManifest: AgentCustomModelManifest? = null,
    val isImportingModel: Boolean = false,
    val modelRuntimeStatus: String? = null,
    val colabUrl: String = "",
    val colabConfigured: Boolean = false,
    val colabConnected: Boolean = false,
    val colabChecking: Boolean = false,
    val colabStatus: String = "Not connected",
    val colabError: String? = null,
    val colabStorageError: String? = null,
)

@HiltViewModel
class LocalAgentViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val modelManager: AgentModelManager,
    private val skillDao: AgentSkillDao,
    private val memoryDao: AgentMemoryDao,
    private val messageDao: AgentMessageDao,
    private val pendingActionDao: AgentPendingActionDao,
    private val editJobRepository: AgentEditJobRepository,
    private val colabBridgeClient: ColabBridgeClient,
    private val operationJobStore: OperationJobStore,
    conversationRuntime: AgentConversationRuntime,
) : ViewModel() {
    private val conversationGateway = AgentConversationGateway(conversationRuntime)
    private val conversationOrchestrator = AgentConversationOrchestrator(
        streamPrompt = ::streamModelMessage,
        streamTurnPrompt = ::streamModelTurn,
        sendNativeToolResponses = ::sendNativeToolResponses,
        resetNativeConversation = ::resetNativeConversation,
        sendPrompt = ::sendModelMessage,
    )
    private var activeTurnJob: Job? = null
    private var activeApprovalJob: Job? = null
    private var activeOperationJobId: String? = null
    private var modelIdleUnloadJob: Job? = null
    @Volatile private var unloadAfterCurrentTurnReason: AgentModelUnloadReason? = null
    private var colabHealthMonitorJob: Job? = null
    @Volatile private var colabHealthCheckJob: Job? = null
    @Volatile private var colabConnectJob: Job? = null
    @Volatile private var activeColabHealthCall: Call? = null
    private val colabHealthGeneration = AtomicLong(0L)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "aura-local-llm").apply { priority = Thread.NORM_PRIORITY - 1 }
    }
    private val modelDispatcher: ExecutorCoroutineDispatcher = executor.asCoroutineDispatcher()
    private val modelScope = CoroutineScope(SupervisorJob() + modelDispatcher)
    private val workManager = WorkManager.getInstance(context)
    private val colabCredentialStore = ColabBridgeCredentialStore(context)
    private val agentPreferencesStore = AgentPreferencesStore(context)

    private val _state = MutableStateFlow(LocalAgentUiState())
    val state: StateFlow<LocalAgentUiState> = _state.asStateFlow()
    private val chatHistoryReady = CompletableDeferred<Unit>()
    private val bundledSkillsReady = CompletableDeferred<Unit>()
    private val memoryCallbacks = object : ComponentCallbacks2 {
        @Suppress("DEPRECATION")
        override fun onTrimMemory(level: Int) {
            if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                Timber.i("AURA_MODEL_LIFECYCLE event=trim_memory level=%d generating=%s", level, _state.value.isGeneratingResponse)
                requestModelUnload(AgentModelUnloadReason.APP_BACKGROUND)
            }
            if (AgentMemoryTrimPolicy.shouldCancelActiveGeneration(level) && _state.value.isGeneratingResponse) {
                cancelActiveTurnForMemoryPressure()
            }
        }

        @Deprecated("Android no longer dispatches this callback on recent API levels; retained for older devices.")
        override fun onLowMemory() {
            Timber.w("AURA_MODEL_LIFECYCLE event=low_memory generating=%s", _state.value.isGeneratingResponse)
            cancelActiveTurnForMemoryPressure()
        }

        override fun onConfigurationChanged(newConfig: Configuration) = Unit
    }

    private val llmDownloadObserver = Observer<List<WorkInfo>> { infos ->
        val work = infos.firstOrNull()
        _state.update { current -> current.copy(llmDownload = work.toDownloadState(current.llmDownload)) }
        if (work?.state == WorkInfo.State.SUCCEEDED) {
            modelScope.launch { loadModel() }
        }
    }
    private val inpaintDownloadObserver = Observer<List<WorkInfo>> { infos ->
        val work = infos.firstOrNull()
        _state.update { current -> current.copy(inpaintDownload = work.toDownloadState(current.inpaintDownload)) }
        modelScope.launch {
            val ready = modelManager.modelFile(AgentModelCatalog.INPAINTING.id) != null
            _state.update { current -> current.copy(isInpaintingModelReady = ready) }
        }
    }

    init {
        _state.update { current ->
            current.copy(
                memoryEnabled = agentPreferencesStore.isMemoryEnabled(),
                responseStyle = agentPreferencesStore.responseStyle(),
                idleUnloadSeconds = agentPreferencesStore.idleUnloadSeconds(),
            )
        }
        context.registerComponentCallbacks(memoryCallbacks)
        modelScope.launch {
            runCatching { editJobRepository.recoverInterruptedJobs() }
                .onFailure { Timber.w(it, "Unable to recover interrupted Agent edit jobs") }
        }
        modelScope.launch {
            editJobRepository.observeRecent().collect { jobs ->
                _state.update { current -> current.copy(editJobs = jobs) }
            }
        }
        modelScope.launch {
            operationJobStore.recentJobs.collect { jobs ->
                _state.update { current -> current.copy(operationJobs = jobs) }
            }
        }
        modelScope.launch {
            try {
                ensureBundledSkillsInstalled()
            } catch (error: Exception) {
                Timber.w(error, "Unable to preload Aura's bundled editing skills")
                _state.update { current ->
                    current.copy(agentSettingsError = "Built-in editing guidance could not be installed. Open Settings to retry.")
                }
            } finally {
                bundledSkillsReady.complete(Unit)
            }
        }
        // Restore history before the model enables the chat input.
        modelScope.launch {
            try {
                restoreChatHistory()
            } finally {
                chatHistoryReady.complete(Unit)
            }
        }
        workManager.getWorkInfosForUniqueWorkLiveData("aura-local-model-${AgentModelCatalog.LOCAL_LLM.id}")
            .observeForever(llmDownloadObserver)
        workManager.getWorkInfosForUniqueWorkLiveData("aura-local-model-${AgentModelCatalog.INPAINTING.id}")
            .observeForever(inpaintDownloadObserver)
        modelScope.launch { updateInitialModelState() }
        val savedColabUrl = colabCredentialStore.savedUrl()
        _state.update { current ->
            current.copy(
                colabStorageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError,
                colabUrl = savedColabUrl ?: current.colabUrl,
                colabConfigured = savedColabUrl != null || current.colabConfigured,
                colabStatus = if (savedColabUrl != null) "Saved · reconnect to check" else current.colabStatus,
            )
        }
        modelScope.launch {
            skillDao.observeSkills().collect { skills ->
                _state.update { current -> current.copy(installedSkills = skills.size, agentSkills = skills) }
            }
        }
        modelScope.launch {
            memoryDao.observeMemories().collect { memories ->
                _state.update { current -> current.copy(memories = memories) }
            }
        }
        modelScope.launch {
            refreshSelectedModelInfo()
            updateInitialModelState()
        }
    }

    fun downloadTextModel() {
        if (_state.value.isThinking || _state.value.isImportingModel) return
        modelScope.launch {
            modelIdleUnloadJob?.cancel()
            conversationGateway.close()
            _state.update { it.copy(isModelReady = false, isLoadingModel = false, modelRuntimeStatus = "Switching to Qwen3.5 0.8B…") }
            unloadAfterCurrentTurnReason = null
            modelManager.selectBuiltInModel()
            refreshSelectedModelInfo()
            val compatibility = modelManager.compatibility(AgentModelCatalog.LOCAL_LLM.id)
            if (compatibility?.isSupported != true) {
                val message = compatibility?.reason ?: "The Qwen model is not available for this device."
                _state.update { it.copy(modelError = message, llmDownload = AgentDownloadState("Memory constrained", 0, message)) }
                return@launch
            }
            runCatching { modelManager.startDownload(AgentModelCatalog.LOCAL_LLM.id) }
                .onFailure { error -> _state.update { it.copy(modelError = error.message ?: "Unable to start model download") } }
                .onSuccess { _state.update { it.copy(llmDownload = AgentDownloadState("Queued", 0)) } }
        }
    }

    fun downloadInpaintingModel() {
        val compatibility = modelManager.compatibility(AgentModelCatalog.INPAINTING.id)
        if (compatibility?.isSupported != true) {
            val message = compatibility?.reason ?: "The LaMa model is not available for this device."
            _state.update { it.copy(inpaintDownload = AgentDownloadState("Unsupported", 0, message)) }
            return
        }
        runCatching { modelManager.startDownload(AgentModelCatalog.INPAINTING.id) }
            .onFailure { error -> _state.update { it.copy(inpaintDownload = AgentDownloadState("Unable to start", 0, error.message)) } }
            .onSuccess { _state.update { it.copy(inpaintDownload = AgentDownloadState("Queued", 0)) } }
    }

    fun connectColab(url: String, token: String) {
        if (_state.value.colabChecking || _state.value.colabStorageError != null) return
        stopColabHealthMonitor()
        colabHealthGeneration.incrementAndGet()
        activeColabHealthCall?.cancel()
        activeColabHealthCall = null
        colabConnectJob?.cancel()
        val generation = colabHealthGeneration.get()
        _state.update { it.copy(colabChecking = true, colabError = null, colabStatus = "Checking Colab tunnel…") }
        val job = modelScope.launch {
            runCatching {
                val normalizedUrl = ColabEndpointRules.normalizeBaseUrl(url)
                val normalizedToken = if (token.isBlank()) {
                    colabCredentialStore.tokenFor(normalizedUrl) ?: run {
                        colabCredentialStore.readError?.let { throw IllegalStateException(it) }
                        error("Paste the access token from your running Colab notebook.")
                    }
                } else ColabEndpointRules.validateToken(token)
                val health = colabBridgeClient.checkConnection(normalizedUrl, normalizedToken) { call ->
                    activeColabHealthCall = call
                    if (!ColabHealthPolicy.shouldApplyResult(generation, colabHealthGeneration.get())) call.cancel()
                }
                if (!ColabHealthPolicy.shouldApplyResult(generation, colabHealthGeneration.get())) {
                    throw CancellationException("Colab check was cancelled because Aura left the foreground.")
                }
                colabCredentialStore.save(normalizedUrl, normalizedToken)
                normalizedUrl to health
            }.onSuccess { (normalizedUrl, health) ->
                if (!ColabHealthPolicy.shouldApplyResult(generation, colabHealthGeneration.get())) return@onSuccess
                _state.update {
                    it.copy(
                        colabUrl = normalizedUrl,
                        colabConfigured = true,
                        colabConnected = true,
                        colabChecking = false,
                        colabStatus = "Connected · ${health.gpu} · ${if (health.modelLoaded) "model ready" else "model loading on Colab"}",
                        colabError = null,
                    )
                }
                startColabHealthMonitor()
            }.onFailure { error ->
                if (error is CancellationException) throw error
                if (!ColabHealthPolicy.shouldApplyResult(generation, colabHealthGeneration.get())) return@onFailure
                _state.update {
                    it.copy(
                        colabChecking = false,
                        colabConnected = false,
                        colabStatus = "Not connected",
                        colabError = error.message ?: "Unable to connect to Colab.",
                        colabStorageError = colabCredentialStore.initializationError
                            ?: colabCredentialStore.readError
                            ?: error.message?.takeIf { message ->
                                message.contains("secure credential storage", ignoreCase = true) ||
                                    message.contains("secure storage could not be read", ignoreCase = true)
                            },
                    )
                }
            }
        }
        colabConnectJob = job
        job.invokeOnCompletion {
            if (colabConnectJob === job) {
                colabConnectJob = null
                activeColabHealthCall = null
            }
        }
    }

    fun retryColabSecureStorage() {
        colabCredentialStore.retryInitialization()
        val savedUrl = colabCredentialStore.savedUrl()
        val storageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError
        _state.update { current ->
            current.copy(
                colabStorageError = storageError,
                colabUrl = savedUrl ?: current.colabUrl,
                colabConfigured = savedUrl != null || current.colabConfigured,
                colabError = if (storageError == null) null else current.colabError,
            )
        }
    }

    fun disconnectColab() {
        colabHealthGeneration.incrementAndGet()
        activeColabHealthCall?.cancel()
        activeColabHealthCall = null
        colabConnectJob?.cancel()
        colabConnectJob = null
        colabHealthCheckJob?.cancel()
        colabHealthCheckJob = null
        stopColabHealthMonitor()
        colabCredentialStore.clear()
        _state.update {
            it.copy(
                colabUrl = "",
                colabConfigured = false,
                colabConnected = false,
                colabChecking = false,
                colabStatus = "Not connected",
                colabError = null,
                colabStorageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError,
            )
        }
    }

    /** Called by the host lifecycle so a stale tunnel is revalidated after returning to Aura. */
    fun onAppResumed() {
        if (!_state.value.colabConnected) return
        startColabHealthMonitor()
        launchColabHealthCheck()
    }

    /** Avoid periodic network work while the app is not visible. */
    fun onAppBackgrounded() {
        val wasHealthCheckRunning = _state.value.colabChecking
        colabHealthGeneration.incrementAndGet()
        activeColabHealthCall?.cancel()
        activeColabHealthCall = null
        colabConnectJob?.cancel()
        colabConnectJob = null
        colabHealthCheckJob?.cancel()
        colabHealthCheckJob = null
        stopColabHealthMonitor()
        if (wasHealthCheckRunning) {
            _state.update { current ->
                if (current.colabConnected) current.copy(
                    colabChecking = false,
                    colabStatus = "Connected · recheck when resumed",
                ) else current.copy(
                    colabChecking = false,
                    colabStatus = "Not connected",
                    colabError = null,
                )
            }
        }
    }

    private fun startColabHealthMonitor() {
        if (!_state.value.colabConnected || colabHealthMonitorJob?.isActive == true) return
        colabHealthMonitorJob = modelScope.launch {
            while (isActive && _state.value.colabConnected) {
                delay(ColabHealthPolicy.CHECK_INTERVAL_MS)
                if (!isActive || !_state.value.colabConnected) break
                launchColabHealthCheck()
            }
        }
    }

    private fun stopColabHealthMonitor() {
        colabHealthMonitorJob?.cancel()
        colabHealthMonitorJob = null
    }

    private fun launchColabHealthCheck() {
        if (colabHealthCheckJob?.isActive == true) return
        val generation = colabHealthGeneration.get()
        val job = modelScope.launch {
            checkColabHealth(generation)
        }
        colabHealthCheckJob = job
        job.invokeOnCompletion {
            if (colabHealthCheckJob === job) {
                colabHealthCheckJob = null
                activeColabHealthCall = null
            }
        }
    }

    private suspend fun checkColabHealth(generation: Long) {
        if (!ColabHealthPolicy.shouldApplyResult(generation, colabHealthGeneration.get())) return
        val snapshot = _state.value
        if (!ColabHealthPolicy.shouldCheck(snapshot.colabConnected, snapshot.colabChecking)) return
        val url = snapshot.colabUrl
        val token = colabCredentialStore.tokenFor(url)
        if (token.isNullOrBlank()) {
            val storageError = colabCredentialStore.initializationError ?: colabCredentialStore.readError
            _state.update { current ->
                if (!ColabHealthPolicy.shouldApplyResult(generation, colabHealthGeneration.get()) || current.colabUrl != url || !current.colabConnected) current
                else current.copy(
                    colabConnected = false,
                    colabChecking = false,
                    colabStatus = if (storageError != null) "Secure storage unavailable" else "Connection lost · reconnect",
                    colabError = storageError ?: "The saved Colab token is unavailable. Reconnect to the running notebook.",
                    colabStorageError = storageError,
                )
            }
            return
        }

        _state.update { current ->
            if (current.colabUrl == url && current.colabConnected) {
                current.copy(colabChecking = true, colabError = null, colabStatus = "Checking Colab tunnel…")
            } else current
        }
        runCatching {
            colabBridgeClient.checkConnection(url, token) { call ->
                activeColabHealthCall = call
                if (!ColabHealthPolicy.shouldApplyResult(generation, colabHealthGeneration.get())) call.cancel()
            }
        }
            .onSuccess { health ->
                _state.update { current ->
                    if (!ColabHealthPolicy.shouldApplyResult(generation, colabHealthGeneration.get()) || current.colabUrl != url || !current.colabConnected) current
                    else current.copy(
                        colabChecking = false,
                        colabConnected = true,
                        colabStatus = "Connected · ${health.gpu} · ${if (health.modelLoaded) "model ready" else "model loading on Colab"}",
                        colabError = null,
                    )
                }
            }
            .onFailure { error ->
                if (error is CancellationException) throw error
                _state.update { current ->
                    if (!ColabHealthPolicy.shouldApplyResult(generation, colabHealthGeneration.get()) || current.colabUrl != url || !current.colabConnected) current
                    else current.copy(
                        colabChecking = false,
                        colabConnected = false,
                        colabStatus = "Connection lost · reconnect",
                        colabError = error.message ?: "Colab is no longer reachable. Reconnect to continue.",
                    )
                }
            }
    }

    fun sendMessage(prompt: String, mediaContext: MediaItem? = null, attachments: List<MediaItem> = emptyList()) {
        val trimmed = prompt.trim().take(1_000)
        if (trimmed.isBlank() || _state.value.isThinking || _state.value.isImportingModel) return
        val safeAttachments = AgentAttachmentPolicy.sanitize(attachments)
        val contextMedia = mediaContext ?: safeAttachments.singleOrNull()
        val messageAttachments = AgentAttachmentPolicy.sanitize(listOfNotNull(mediaContext) + safeAttachments)
        val baseContextualPrompt = when {
            contextMedia?.isVideo == true ->
                AgentVideoMediaContextPolicy.promptWithCurrentVideo(trimmed, contextMedia.durationMillis)
            contextMedia != null ->
                AgentMediaContextPolicy.promptWithCurrentPhoto(trimmed, contextMedia.displayName, contextMedia.width, contextMedia.height)
            else -> trimmed
        }
        val contextualPrompt = AgentAttachmentPolicy.appendMetadataPrompt(baseContextualPrompt, messageAttachments)
        val deterministicAction = AgentLocalCommandRouter.resolve(trimmed, hasCurrentVideo = contextMedia?.isVideo == true)
        val operationJobId = operationJobStore.start(
            operation = "AGENT_TURN",
            sourceContentUri = contextMedia?.contentUri,
            message = "Preparing Aura Agent response",
        )
        activeOperationJobId = operationJobId
        if (deterministicAction != null) {
            _state.update { current ->
                current.copy(pendingActions = emptyList(), isThinking = true, isGeneratingResponse = false, streamingMessage = null, modelError = null)
            }
            activeTurnJob = modelScope.launch {
                operationJobStore.markRunning(operationJobId, "Preparing a gallery action")
                try {
                    chatHistoryReady.await()
                    bundledSkillsReady.await()
                    pendingActionDao.clearPendingActions()
                    _state.update { it.copy(pendingActions = emptyList(), isProcessingPendingActions = false) }
                    val userMessage = appendChatMessage(
                        AgentChatEntry(
                            fromUser = true,
                            text = trimmed,
                            attachmentUris = messageAttachments.map(MediaItem::contentUri),
                        ),
                    )
                    val actions = listOf(
                        PendingAgentAction(
                            id = UUID.randomUUID().toString(),
                            tool = deterministicAction.tool,
                            arguments = deterministicAction.arguments.toMutableMap().apply {
                                if (contextMedia != null && !contextMedia.isVideo &&
                                    deterministicAction.tool in setOf("open_ai_erase", "open_tone_editor") &&
                                    AgentMediaContextPolicy.isCurrentPhotoReference(this["query"].orEmpty())
                                ) this["query"] = AgentMediaContextPolicy.CURRENT_PHOTO_QUERY
                            },
                            originalUserPrompt = trimmed,
                        ),
                    )
                    persistPendingActions(
                        actions,
                        requestMessageId = userMessage.id.takeIf { it > 0L },
                        attachmentUris = messageAttachments.map(MediaItem::contentUri),
                    )
                    operationJobStore.awaitingReview(operationJobId, "Gallery action ready for approval")
                    _state.update { current ->
                        current.copy(
                            pendingActions = actions,
                            isProcessingPendingActions = false,
                            isThinking = true,
                            isGeneratingResponse = false,
                            streamingMessage = null,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    operationJobStore.cancel(operationJobId, "Aura Agent action preparation cancelled")
                    throw cancelled
                } catch (error: Exception) {
                    operationJobStore.fail(operationJobId, error.message ?: "Aura Agent action preparation failed")
                    Timber.e(error, "Local Aura navigation command failed")
                    _state.update { current ->
                        current.copy(isThinking = false, isGeneratingResponse = false, modelError = error.message ?: "The navigation command failed.")
                    }
                } finally {
                    activeTurnJob = null
                scheduleIdleUnload()
                }
            }
            return
        }
        _state.update { current ->
            current.copy(pendingActions = emptyList(), isThinking = true, isGeneratingResponse = true, streamingMessage = null, modelError = null)
        }
        activeTurnJob = modelScope.launch {
            operationJobStore.markRunning(operationJobId, "Generating an on-device response")
            try {
                chatHistoryReady.await()
                bundledSkillsReady.await()
                pendingActionDao.clearPendingActions()
                _state.update { it.copy(pendingActions = emptyList(), isProcessingPendingActions = false) }
                val userMessage = appendChatMessage(
                    AgentChatEntry(
                        fromUser = true,
                        text = trimmed,
                        attachmentUris = messageAttachments.map(MediaItem::contentUri),
                    ),
                )
                prepareConversationForTurn(currentUserPrompt = contextualPrompt)
                if (!conversationGateway.isReady) {
                    error("Download the local text model before starting a conversation.")
                }
                val enabledSkills = skillDao.getEnabledSkills()
                val savedMemories = if (agentPreferencesStore.isMemoryEnabled()) {
                    memoryDao.getLatestMemories(AgentMemoryPolicy.MAX_MEMORIES_PER_TURN).map(AgentMemoryEntity::content)
                } else emptyList()
                val streamDecoder = AgentMessageStreamDecoder()
                val parsed = conversationOrchestrator.respondToUserPrompt(
                    userPrompt = contextualPrompt,
                    skills = enabledSkills.map { it.name to it.instructions },
                    memories = savedMemories,
                    responseStyle = agentPreferencesStore.responseStyle(),
                    onMessageDelta = { delta -> publishStreamingDelta(streamDecoder, delta) },
                )
                val actions = parsed.actions.map { action ->
                    PendingAgentAction(UUID.randomUUID().toString(), action.tool, action.arguments, trimmed)
                }
                persistPendingActions(
                    actions,
                    requestMessageId = userMessage.id.takeIf { it > 0L },
                    attachmentUris = messageAttachments.map(MediaItem::contentUri),
                )
                if (actions.isNotEmpty()) operationJobStore.awaitingReview(operationJobId, "Proposed gallery actions need approval")
                else operationJobStore.succeed(operationJobId, "Aura Agent response completed")
                if (parsed.message.isNotBlank()) appendChatMessage(AgentChatEntry(false, parsed.message))
                _state.update { current ->
                    current.copy(pendingActions = actions, isProcessingPendingActions = false, isThinking = actions.isNotEmpty(), isGeneratingResponse = false, streamingMessage = null)
                }
            } catch (cancelled: CancellationException) {
                operationJobStore.cancel(operationJobId, "Aura Agent response cancelled")
                throw cancelled
            } catch (error: Exception) {
                operationJobStore.fail(operationJobId, error.message ?: "Aura Agent request failed")
                Timber.e(error, "Local Aura agent request failed")
                appendChatMessage(AgentChatEntry(false, error.message ?: "The local model could not answer this request."))
                _state.update { current ->
                    current.copy(isThinking = false, isGeneratingResponse = false, streamingMessage = null, modelError = error.message ?: "Local model error")
                }
            } finally {
                activeTurnJob = null
                scheduleIdleUnload()
            }
        }
    }

    /** Persists per-step execution state before the next approved action can run. */
    fun updateApprovedActionStep(step: AgentActionStep) {
        val operationJobId = activeOperationJobId ?: return
        operationJobStore.updateAgentActionStep(
            operationJobId,
            step.actionId,
            step.status,
            step.summary,
        )
    }

    /** Ends a plan at the first failure or editor handoff; no later tool is resumed automatically. */
    internal fun finishApprovedActionPlan(stopReason: AgentActionStopReason, stoppedActionId: String?) {
        val operationJobId = activeOperationJobId ?: return
        val latest = operationJobStore.get(operationJobId)
        val stopped = latest?.agentSteps?.firstOrNull { it.actionId == stoppedActionId }
        val message = when (stopReason) {
            AgentActionStopReason.EDITOR_HANDOFF ->
                "I opened ${stopped?.tool?.replace('_', ' ') ?: "the editor"} for review and stopped the remaining plan. Apply and save in the editor when ready; any remote upload requires its own exact approval."
            AgentActionStopReason.FAILED ->
                "I stopped the plan because ${stopped?.tool?.replace('_', ' ') ?: "an action"} failed. Earlier completed steps are retained; later steps were not run."
            AgentActionStopReason.CONFIRMATION_REQUIRED ->
                "The requested query is waiting for your separate confirmation. Nothing was sent externally, and the remaining plan steps were not run."
            AgentActionStopReason.COMPLETED -> "The approved plan completed."
        }
        viewModelScope.launch {
            operationJobStore.completeAgentActions(operationJobId, message)
            appendChatMessage(AgentChatEntry(false, message))
            _state.update { current ->
                current.copy(
                    isThinking = false,
                    isGeneratingResponse = false,
                    isProcessingPendingActions = false,
                    streamingMessage = null,
                )
            }
            if (activeOperationJobId == operationJobId) activeOperationJobId = null
        }
    }

    fun provideToolResults(results: List<Pair<String, String>>, originalPrompt: String) {
        if (results.isEmpty()) return
        val operationJobId = activeOperationJobId?.takeUnless { operationJobStore.get(it)?.status?.isTerminal == true }
            ?: operationJobStore.start("AGENT_ACTION", message = "Continuing approved Aura actions").also { activeOperationJobId = it }
        _state.update { it.copy(isThinking = true, isGeneratingResponse = true, streamingMessage = null, pendingActions = emptyList()) }
        activeTurnJob = modelScope.launch {
            try {
                operationJobStore.markRunning(operationJobId, "Returning approved action results to Aura", preserveError = true)
                // The dispatcher persisted each result as it completed. Do not count the batch twice.
                chatHistoryReady.await()
                bundledSkillsReady.await()
                prepareConversationForTurn(currentUserPrompt = originalPrompt)
                if (!conversationGateway.isReady) error("The selected local model is unavailable. Check the model and available RAM, then retry.")
                val enabledSkills = skillDao.getEnabledSkills()
                val savedMemories = if (agentPreferencesStore.isMemoryEnabled()) {
                    memoryDao.getLatestMemories(AgentMemoryPolicy.MAX_MEMORIES_PER_TURN).map(AgentMemoryEntity::content)
                } else emptyList()
                val streamDecoder = AgentMessageStreamDecoder()
                val parsed = conversationOrchestrator.continueAfterToolResults(
                    results = results,
                    originalUserPrompt = originalPrompt,
                    skills = enabledSkills.map { it.name to it.instructions },
                    memories = savedMemories,
                    responseStyle = agentPreferencesStore.responseStyle(),
                    onMessageDelta = { delta -> publishStreamingDelta(streamDecoder, delta) },
                )
                val actions = parsed.actions.map { action ->
                    PendingAgentAction(UUID.randomUUID().toString(), action.tool, action.arguments, originalPrompt)
                }
                persistPendingActions(actions)
                if (actions.isNotEmpty()) operationJobStore.awaitingReview(operationJobId, "Further gallery actions need approval")
                else {
                    operationJobStore.completeAgentActions(operationJobId)
                    if (activeOperationJobId == operationJobId) activeOperationJobId = null
                }
                if (parsed.message.isNotBlank()) appendChatMessage(AgentChatEntry(false, parsed.message))
                _state.update { current ->
                    current.copy(pendingActions = actions, isProcessingPendingActions = false, isThinking = actions.isNotEmpty(), isGeneratingResponse = false, streamingMessage = null)
                }
            } catch (cancelled: CancellationException) {
                operationJobStore.cancel(operationJobId, "Aura Agent action continuation cancelled")
                throw cancelled
            } catch (error: Exception) {
                operationJobStore.completeAgentActions(
                    operationJobId,
                    "The approved tool actions finished, but Aura couldn't prepare the follow-up reply: ${error.message ?: "local model error"}",
                )
                Timber.e(error, "Local Aura tool-result continuation failed")
                appendChatMessage(AgentChatEntry(false, error.message ?: "The local model couldn't process the tool result."))
                _state.update { current ->
                    current.copy(isThinking = false, isGeneratingResponse = false, streamingMessage = null)
                }
            } finally {
                activeTurnJob = null
                scheduleIdleUnload()
            }
        }
    }


    private fun publishStreamingDelta(decoder: AgentMessageStreamDecoder, delta: String) {
        val partial = decoder.append(delta)
        if (partial == null && !decoder.isTruncated) return
        val preview = partial.orEmpty()
        if (preview.isBlank()) return
        val truthfulPreview = AgentResponseTruthPolicy.normalize(preview)
        val visibleText = if (decoder.isTruncated) {
            truthfulPreview.take(900) + "\n\n[Live preview reached its size limit. Aura is still processing the full response.]"
        } else {
            truthfulPreview.take(1_200)
        }
        _state.update { current -> current.copy(streamingMessage = visibleText) }
    }

    private suspend fun sendNativeToolResponses(results: List<Pair<String, String>>): AgentConversationTurn? {
        if (!conversationGateway.isReady) return null
        var retryStarted = false
        return try {
            conversationGateway.sendToolResponsesWithRecovery(results) { error ->
                retryStarted = true
                Timber.w(error, "Local model tool-response send failed; rebuilding the on-device conversation once")
                _state.update { it.copy(isRetrying = true, isModelReady = false, isLoadingModel = false) }
                if (error is AgentNativeToolResponseMismatchException) {
                    prepareConversationForTurn(currentUserPrompt = null)
                } else {
                    loadModel()
                }
            }
        } finally {
            if (retryStarted) _state.update { it.copy(isRetrying = false) }
        }
    }

    private suspend fun resetNativeConversation() {
        modelIdleUnloadJob?.cancel()
        unloadAfterCurrentTurnReason = null
        conversationGateway.cancel()
        _state.update { current ->
            current.copy(
                isModelReady = false,
                isLoadingModel = false,
                modelRuntimeStatus = "Refreshing local chat context…",
            )
        }
        prepareConversationForTurn(currentUserPrompt = null)
    }

    private fun cancelActiveTurnForMemoryPressure() {
        val activeJob = activeTurnJob
        activeTurnJob = null
        val approvalJob = activeApprovalJob
        activeApprovalJob = null
        val hasActiveWork = activeJob != null || approvalJob != null
        val operationToCancel = if (hasActiveWork) activeOperationJobId.also { activeOperationJobId = null } else null
        activeJob?.cancel(CancellationException("Aura Agent generation cancelled to release memory."))
        approvalJob?.cancel(CancellationException("Aura Agent approved actions cancelled to release memory."))
        modelIdleUnloadJob?.cancel()
        unloadAfterCurrentTurnReason = AgentModelUnloadReason.MEMORY_PRESSURE
        _state.update { current ->
            if (!hasActiveWork) {
                current.copy(
                    isModelReady = false,
                    isLoadingModel = false,
                    modelRuntimeStatus = "Unloaded · Android memory pressure",
                )
            } else {
                current.copy(
                    isThinking = current.pendingActions.isNotEmpty(),
                    isGeneratingResponse = false,
                    isModelReady = false,
                    isLoadingModel = false,
                    isRetrying = false,
                    streamingMessage = null,
                    isProcessingPendingActions = false,
                    modelError = "Aura stopped active work to release device memory. Check operation history before retrying.",
                    modelRuntimeStatus = "Unloaded · Android memory pressure",
                )
            }
        }
        modelScope.launch {
            operationToCancel?.let { operationJobStore.cancel(it, "Aura Agent stopped by Android memory pressure") }
            conversationGateway.cancel()
            requestModelUnload(AgentModelUnloadReason.MEMORY_PRESSURE)
        }
    }

    private suspend fun streamModelTurn(prompt: String, onText: (String) -> Unit): AgentConversationTurn {
        if (!conversationGateway.isReady) error("The local conversation is not ready.")
        var retryStarted = false
        return try {
            conversationGateway.streamTurnWithRecovery(prompt, onText) { error ->
                retryStarted = true
                Timber.w(error, "Local model structured stream failed; rebuilding the on-device conversation once")
                _state.update { it.copy(isRetrying = true, isModelReady = false, isLoadingModel = false) }
                loadModel()
            }
        } finally {
            if (retryStarted) _state.update { it.copy(isRetrying = false) }
        }
    }

    private suspend fun streamModelMessage(prompt: String, onText: (String) -> Unit): String {
        if (!conversationGateway.isReady) error("The local conversation is not ready.")
        var retryStarted = false
        return try {
            conversationGateway.streamMessageWithRecovery(prompt, onText) { error ->
                retryStarted = true
                Timber.w(error, "Local model stream failed; rebuilding the on-device conversation once")
                _state.update { it.copy(isRetrying = true, isModelReady = false, isLoadingModel = false) }
                loadModel()
            }
        } finally {
            if (retryStarted) _state.update { it.copy(isRetrying = false) }
        }
    }

    /** Consumes a proposal only after the user taps Approve. Restored rows never execute themselves. */
    fun approvePendingActions(onApproved: suspend (List<PendingAgentAction>) -> Unit) {
        if (
            _state.value.pendingActions.isEmpty() ||
            _state.value.isProcessingPendingActions ||
            activeApprovalJob?.isActive == true
        ) return
        val operationJobId = activeOperationJobId?.takeUnless { operationJobStore.get(it)?.status?.isTerminal == true }
            ?: operationJobStore.start("AGENT_ACTION", message = "Executing user-approved Aura actions").also { activeOperationJobId = it }
        _state.update {
            it.copy(isProcessingPendingActions = true, isGeneratingResponse = true, modelError = null)
        }
        val approvalJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            operationJobStore.markRunning(operationJobId, "Executing user-approved gallery actions", preserveError = true)
            try {
                chatHistoryReady.await()
                // Read and validate first. Keep the proposal durable until all editor approvals
                // have been prepared, so a transient database error does not silently consume it.
                val pendingRows = pendingActionDao.getPendingActions()
                val candidates = pendingRows.mapNotNull { row ->
                    runCatching { row.toPendingAgentAction() }
                        .onFailure { error -> Timber.w(error, "Discarding malformed persisted Aura action") }
                        .getOrNull()
                }
                check(candidates.size == pendingRows.size) {
                    "The saved action proposal could not be fully decoded. Review it again before approval."
                }
                val candidatePlan = when (val validation = AgentTaskPlanValidator.validate(
                    AgentTaskPlanValidator.sequential(
                        taskId = operationJobId,
                        steps = candidates.map { AgentTaskStepDraft(it.id, it.tool, it.arguments) },
                    ),
                )) {
                    is AgentTaskPlanValidation.Valid -> validation.plan
                    is AgentTaskPlanValidation.Rejected -> error(validation.reason)
                }
                val approved = candidates.filter { action ->
                    if (action.tool !in AGENT_EDIT_TOOL_NAMES) return@filter true
                    val accepted = editJobRepository.approve(action.id)
                    if (!accepted) Timber.e("Blocked Agent editor action without an approvable Room edit job: %s", action.id)
                    accepted
                }
                val validatedTaskPlan = when {
                    approved.isEmpty() -> null
                    approved.size == candidates.size -> candidatePlan
                    else -> when (val validation = AgentTaskPlanValidator.validate(
                        AgentTaskPlanValidator.sequential(
                            taskId = operationJobId,
                            steps = approved.map { AgentTaskStepDraft(it.id, it.tool, it.arguments) },
                        ),
                    )) {
                        is AgentTaskPlanValidation.Valid -> validation.plan
                        is AgentTaskPlanValidation.Rejected -> error(validation.reason)
                    }
                }
                // Compare the exact ordered IDs the user reviewed before consuming anything.
                // This is the durable duplicate-tap / stale-proposal boundary.
                val consumedRows = pendingActionDao.takePendingActions(pendingRows.map { it.id })
                    ?: error("The pending action proposal changed before approval completed. Review the current proposal and try again.")
                check(consumedRows.map { it.id } == pendingRows.map { it.id }) {
                    "Aura could not claim the exact approved action proposal."
                }
                val rejectedEditJobs = candidates.size - approved.size
                _state.update { current ->
                    current.copy(
                        pendingActions = emptyList(),
                        isProcessingPendingActions = false,
                        // The composer shows Stop while this separately scoped action batch runs.
                        isThinking = approved.isNotEmpty(),
                        isGeneratingResponse = approved.isNotEmpty(),
                        modelError = when {
                            approved.isEmpty() -> "These actions are no longer available. Ask Aura to prepare them again."
                            rejectedEditJobs > 0 -> "Some edit actions could not be approved and were safely skipped."
                            else -> null
                        },
                    )
                }
                if (approved.isNotEmpty()) {
                    val validatedSteps = requireNotNull(validatedTaskPlan).steps
                    operationJobStore.appendAgentActionPlan(
                        operationJobId,
                        validatedSteps.mapIndexed { index, step ->
                            AgentActionStep(
                                actionId = step.stepId,
                                sequence = index,
                                tool = step.capability.tool,
                                dependsOnActionIds = step.dependsOnStepIds,
                                riskTier = step.riskTier.name,
                                requiredPreconditions = step.requiredPreconditions.map { it.name },
                                postcondition = step.postcondition,
                                idempotencyKey = step.idempotencyKey,
                                argumentsSha256 = step.argumentsSha256,
                            )
                        },
                    )
                    onApproved(approved)
                } else {
                    operationJobStore.fail(operationJobId, "No valid approved Aura actions remained")
                }
            } catch (cancelled: CancellationException) {
                operationJobStore.cancel(operationJobId, "Aura action approval cancelled")
                _state.update { current ->
                    current.copy(
                        isProcessingPendingActions = false,
                        isThinking = current.pendingActions.isNotEmpty(),
                        isGeneratingResponse = false,
                        streamingMessage = null,
                        modelError = if (current.pendingActions.isEmpty()) {
                            "Approval was cancelled. Some approved actions may already have completed; check operation history before retrying."
                        } else {
                            current.modelError
                        },
                    )
                }
                throw cancelled
            } catch (error: Exception) {
                operationJobStore.fail(operationJobId, error.message ?: "Unable to consume approved Aura actions")
                Timber.e(error, "Unable to consume approved Aura actions")
                val remaining = runCatching { pendingActionDao.getPendingActions().mapNotNull { row ->
                    runCatching { row.toPendingAgentAction() }
                        .onFailure { parseError -> Timber.w(parseError, "Ignoring malformed restored Aura action") }
                        .getOrNull()
                } }.getOrDefault(emptyList())
                _state.update { current ->
                    current.copy(
                        pendingActions = remaining,
                        isProcessingPendingActions = false,
                        isThinking = remaining.isNotEmpty(),
                        isGeneratingResponse = false,
                        streamingMessage = null,
                        modelError = error.message
                            ?: "Aura couldn't finish approval. Check operation history before retrying; the action may not have run.",
                    )
                }
            }
        }
        activeApprovalJob = approvalJob
        approvalJob.invokeOnCompletion {
            if (activeApprovalJob === approvalJob) activeApprovalJob = null
        }
        approvalJob.start()
    }

    /** Explicitly discards an unapproved proposal without running any of its tools. */
    fun dismissPendingActions() {
        if (_state.value.isProcessingPendingActions || _state.value.pendingActions.isEmpty()) return
        activeOperationJobId?.let { operationJobStore.cancel(it, "Proposed Aura actions discarded by user") }
        activeOperationJobId = null
        _state.update { it.copy(isProcessingPendingActions = true) }
        modelScope.launch {
            try {
                chatHistoryReady.await()
                val rows = pendingActionDao.getPendingActions()
                val pending = rows.mapNotNull { row -> runCatching { row.toPendingAgentAction() }.getOrNull() }
                pending.filter { it.tool in AGENT_EDIT_TOOL_NAMES }.forEach { action -> editJobRepository.discard(action.id) }
                val count = rows.size
                pendingActionDao.clearPendingActions()
                _state.update { current ->
                    current.copy(pendingActions = emptyList(), isProcessingPendingActions = false, isThinking = false)
                }
                if (count > 0) appendChatMessage(AgentChatEntry(false, "Discarded $count proposed action(s). Nothing was changed."))
                // A native LiteRT-LM tool call remains unresolved after user dismissal.
                // Recreate the conversation from persisted chat history so the next user turn
                // cannot be sent into a session that is still waiting for ToolResponse messages.
                if (conversationGateway.hasPendingNativeToolCalls) {
                    conversationGateway.close()
                    _state.update {
                        it.copy(
                            isModelReady = false,
                            isLoadingModel = false,
                            modelRuntimeStatus = "Refreshing local chat context…",
                        )
                    }
                    prepareConversationForTurn(currentUserPrompt = null)
                }
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(isProcessingPendingActions = false) }
                throw cancelled
            } catch (error: Exception) {
                Timber.w(error, "Unable to discard pending Aura actions")
                _state.update { it.copy(isProcessingPendingActions = false, modelError = error.message ?: "Aura couldn't discard the pending actions.") }
            }
        }
    }

    /** Stops the active native generation and recreates the local session for the next turn. */
    fun stopGeneration() {
        val approvalJob = activeApprovalJob?.takeIf { it.isActive }
        if (approvalJob != null) {
            // The dispatcher can launch the follow-up model turn before the approval callback
            // returns. Also, native tool calls remain pending during approval-only execution, so
            // Stop must discard that session even when the follow-up job has not started yet.
            val followUpJob = activeTurnJob?.takeIf { it.isActive }
            val hasPendingNativeToolCalls = conversationGateway.hasPendingNativeToolCalls
            val shouldReloadConversation = followUpJob != null || hasPendingNativeToolCalls
            activeApprovalJob = null
            activeTurnJob = null
            activeOperationJobId?.let {
                operationJobStore.cancel(it, "Aura Agent approved action execution stopped by user")
            }
            activeOperationJobId = null
            AgentExecutionStopper.cancelActiveJobs(
                approvalJob = approvalJob,
                followUpJob = followUpJob,
                hasPendingNativeToolCalls = hasPendingNativeToolCalls,
                cause = CancellationException("Aura Agent approved action execution stopped by user."),
                cancelConversation = { conversationGateway.cancel() },
            )
            _state.update { current ->
                current.copy(
                    isThinking = current.pendingActions.isNotEmpty(),
                    isGeneratingResponse = false,
                    isModelReady = if (shouldReloadConversation) false else current.isModelReady,
                    isLoadingModel = if (shouldReloadConversation) false else current.isLoadingModel,
                    isRetrying = false,
                    isProcessingPendingActions = false,
                    streamingMessage = null,
                    modelError = "Approved actions stopped. Some may have completed; check operation history before retrying.",
                )
            }
            if (shouldReloadConversation) modelScope.launch { loadModel() }
            return
        }

        val job = activeTurnJob ?: return
        activeTurnJob = null
        activeOperationJobId?.let { operationJobStore.cancel(it, "Aura Agent generation stopped") }
        activeOperationJobId = null
        conversationGateway.cancel()
        job.cancel()
        _state.update { current ->
            current.copy(
                isThinking = false,
                isGeneratingResponse = false,
                isModelReady = false,
                isLoadingModel = false,
                isRetrying = false,
                streamingMessage = null,
                pendingActions = emptyList(),
            )
        }
        modelScope.launch { loadModel() }
    }

    /**
     * Retries once after rebuilding a failed LiteRT conversation. User/tool messages are kept
     * local and the original prompt is reused; non-model failures are never retried.
     */
    private suspend fun sendModelMessage(prompt: String): String {
        if (!conversationGateway.isReady) error("The local conversation is not ready.")
        var retryStarted = false
        return try {
            conversationGateway.sendMessageWithRecovery(prompt) { error ->
                retryStarted = true
                Timber.w(error, "Local model inference failed; rebuilding the on-device conversation once")
                _state.update { it.copy(isRetrying = true, isModelReady = false, isLoadingModel = false) }
                loadModel()
            }
        } finally {
            if (retryStarted) _state.update { it.copy(isRetrying = false) }
        }
    }



    fun importCustomModel(uri: Uri) {
        if (_state.value.isThinking || _state.value.isLoadingModel || _state.value.isImportingModel) {
            _state.update { it.copy(modelError = "Wait for the current model operation to finish before importing another model.") }
            return
        }
        modelScope.launch {
            modelIdleUnloadJob?.cancel()
            _state.update { it.copy(isImportingModel = true, modelError = null, modelRuntimeStatus = "Preparing custom model import…") }
            try {
                conversationGateway.close()
                _state.update { it.copy(isModelReady = false) }
                val selection = modelManager.importCustomModel(uri)
                _state.update {
                    it.copy(
                        selectedModelName = selection.displayName,
                        selectedModelSizeBytes = selection.sizeBytes,
                        selectedModelIsCustom = true,
                        selectedModelManifest = selection.manifest,
                        llmDownload = AgentDownloadState("Imported", 100),
                        modelRuntimeStatus = "Imported · checking device memory",
                        isImportingModel = false,
                    )
                }
                loadModel()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.w(error, "Unable to import custom LiteRT-LM model")
                _state.update { it.copy(modelError = error.message ?: "Aura couldn't import that local model.", modelRuntimeStatus = "Import failed") }
            } finally {
                _state.update { it.copy(isImportingModel = false) }
            }
        }
    }

    fun useBuiltInModel() {
        if (_state.value.isThinking || _state.value.isImportingModel) return
        modelScope.launch {
            modelIdleUnloadJob?.cancel()
            conversationGateway.close()
            _state.update { it.copy(isModelReady = false, isLoadingModel = false, modelRuntimeStatus = "Switching to Qwen3.5 0.8B…") }
            unloadAfterCurrentTurnReason = null
            modelManager.selectBuiltInModel()
            refreshSelectedModelInfo()
            val file = modelManager.selectedModelFile()
            if (file != null) loadModel()
            else _state.update { it.copy(isModelReady = false, llmDownload = AgentDownloadState("Not downloaded", 0), modelRuntimeStatus = "Built-in model selected · download to use") }
        }
    }

    fun removeCustomModel() {
        if (_state.value.isThinking || _state.value.isImportingModel) return
        modelScope.launch {
            try {
                modelIdleUnloadJob?.cancel()
                conversationGateway.close()
                _state.update { it.copy(isModelReady = false, isLoadingModel = false, modelRuntimeStatus = "Removing custom model…") }
                unloadAfterCurrentTurnReason = null
                modelManager.removeCustomModel()
                refreshSelectedModelInfo()
                val file = modelManager.selectedModelFile()
                if (file != null) loadModel()
                else _state.update { it.copy(isModelReady = false, llmDownload = AgentDownloadState("Not downloaded", 0), modelRuntimeStatus = "Custom model removed · built-in model not downloaded") }
            } catch (error: Exception) {
                _state.update { it.copy(modelError = error.message ?: "Aura couldn't remove the imported model.") }
            }
        }
    }

    fun loadModelNow() {
        if (_state.value.isThinking || _state.value.isImportingModel) return
        modelScope.launch { loadModel() }
    }

    fun suspendModelForNavigation() {
        requestModelUnload(AgentModelUnloadReason.NAVIGATION)
    }

    fun unloadModel() {
        if (_state.value.isThinking || _state.value.isLoadingModel || _state.value.isImportingModel) {
            _state.update { it.copy(modelError = "Aura can't unload the model while it is working. Stop the response first.") }
            return
        }
        modelScope.launch {
            Timber.i("AURA_MODEL_LIFECYCLE event=unload_requested reason=%s", AgentModelUnloadReason.MANUAL.name)
            modelIdleUnloadJob?.cancel()
            closeModelSession(AgentModelUnloadReason.MANUAL)
            unloadAfterCurrentTurnReason = null
            _state.update { current ->
                current.copy(
                    isModelReady = false,
                    isLoadingModel = false,
                    llmDownload = if (current.llmDownload.status == "Ready") AgentDownloadState("Downloaded", 100) else current.llmDownload,
                    modelRuntimeStatus = "Unloaded · ${AgentModelUnloadReason.MANUAL.statusLabel}",
                )
            }
        }
    }

    fun setIdleUnloadSeconds(seconds: Int) {
        agentPreferencesStore.setIdleUnloadSeconds(seconds)
        _state.update { it.copy(idleUnloadSeconds = seconds) }
        if (conversationGateway.isReady) scheduleIdleUnload()
    }

    private fun scheduleIdleUnload() {
        modelIdleUnloadJob?.cancel()
        if (!conversationGateway.isReady) return
        val reason = unloadAfterCurrentTurnReason ?: AgentModelUnloadReason.IDLE_TIMEOUT
        val delayMillis = AgentModelUnloadPolicy.delayMillis(reason, agentPreferencesStore.idleUnloadSeconds()) ?: return
        Timber.i("AURA_MODEL_LIFECYCLE event=unload_scheduled reason=%s delay_ms=%d", reason.name, delayMillis)
        modelIdleUnloadJob = modelScope.launch {
            kotlinx.coroutines.delay(delayMillis)
            if (!_state.value.isGeneratingResponse && conversationGateway.isReady) {
                closeModelSession(reason)
                _state.update { current ->
                    current.copy(
                        isModelReady = false,
                        llmDownload = if (current.llmDownload.status == "Ready") AgentDownloadState("Downloaded", 100) else current.llmDownload,
                        modelRuntimeStatus = "Unloaded · ${reason.statusLabel}",
                    )
                }
            }
            unloadAfterCurrentTurnReason = null
        }
    }

    /**
     * Records completion only after LiteRT conversation and engine teardown has returned.
     * The paired memory snapshot makes native memory retention measurable on the next device run.
     */
    private fun closeModelSession(reason: AgentModelUnloadReason) {
        val sessionWasReady = conversationGateway.isReady
        val startedAtMs = SystemClock.elapsedRealtime()
        conversationGateway.close()
        Timber.i(
            "AURA_MODEL_LIFECYCLE event=unload_completed reason=%s session_was_ready=%s duration_ms=%d",
            reason.name,
            sessionWasReady,
            (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L),
        )
        if (sessionWasReady) PerformanceMetrics.logHeapUsage("after_agent_model_unload")
    }

    private fun requestModelUnload(reason: AgentModelUnloadReason) {
        modelScope.launch {
            Timber.i("AURA_MODEL_LIFECYCLE event=unload_requested reason=%s generating=%s", reason.name, _state.value.isGeneratingResponse)
            if (_state.value.isGeneratingResponse) {
                unloadAfterCurrentTurnReason = reason
                return@launch
            }
            modelIdleUnloadJob?.cancel()
            closeModelSession(reason)
            unloadAfterCurrentTurnReason = null
            _state.update { current ->
                current.copy(
                    isModelReady = false,
                    llmDownload = if (current.llmDownload.status == "Ready") AgentDownloadState("Downloaded", 100) else current.llmDownload,
                    modelRuntimeStatus = "Unloaded · ${reason.statusLabel}",
                )
            }
        }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        agentPreferencesStore.setMemoryEnabled(enabled)
        _state.update { it.copy(memoryEnabled = enabled, agentSettingsError = null) }
    }

    fun setResponseStyle(style: AgentResponseStyle) {
        agentPreferencesStore.setResponseStyle(style)
        _state.update { it.copy(responseStyle = style, agentSettingsError = null) }
    }

    fun addMemory(content: String) {
        val normalized = AgentMemoryPolicy.normalize(content)
        if (normalized.isBlank()) {
            _state.update { it.copy(agentSettingsError = "Enter a memory note before saving.") }
            return
        }
        modelScope.launch {
            try {
                if (memoryDao.countMemories() >= AgentMemoryPolicy.MAX_SAVED_MEMORIES) {
                    error("Aura can store up to " + AgentMemoryPolicy.MAX_SAVED_MEMORIES + " memory notes. Remove one before adding another.")
                }
                val now = System.currentTimeMillis()
                memoryDao.insertMemory(AgentMemoryEntity(UUID.randomUUID().toString(), normalized, now, now))
                _state.update { it.copy(agentSettingsError = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.w(error, "Unable to save Aura Agent memory")
                _state.update { it.copy(agentSettingsError = error.message ?: "Aura couldn't save that memory note.") }
            }
        }
    }

    fun deleteMemory(id: String) {
        modelScope.launch {
            runCatching { memoryDao.deleteMemory(id) }
                .onFailure {
                    Timber.w(it, "Unable to delete Aura Agent memory")
                    _state.update { state -> state.copy(agentSettingsError = "Aura couldn't remove that memory note.") }
                }
                .onSuccess { _state.update { state -> state.copy(agentSettingsError = null) } }
        }
    }

    fun clearMemories() {
        modelScope.launch {
            runCatching { memoryDao.clearMemories() }
                .onFailure {
                    Timber.w(it, "Unable to clear Aura Agent memory")
                    _state.update { state -> state.copy(agentSettingsError = "Aura couldn't clear saved memory.") }
                }
                .onSuccess { _state.update { state -> state.copy(agentSettingsError = null) } }
        }
    }

    fun setSkillEnabled(id: String, enabled: Boolean) {
        modelScope.launch {
            runCatching { skillDao.setSkillEnabled(id, enabled) }
                .onFailure {
                    Timber.w(it, "Unable to update Aura Agent skill preference")
                    _state.update { state -> state.copy(agentSettingsError = "Aura couldn't update that skill.") }
                }
                .onSuccess { _state.update { state -> state.copy(agentSettingsError = null) } }
        }
    }

    private suspend fun ensureBundledSkillsInstalled() {
        listOf("image-editing.md", "video-editing.md").forEach { fileName ->
            val markdown = context.assets.open("agent-skills/" + fileName)
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = AgentSkillParser.parse(fileName, markdown)
            skillDao.insertBundledSkillIfMissing(
                AgentSkillEntity(
                    id = parsed.id,
                    name = parsed.name,
                    description = parsed.description,
                    instructions = parsed.instructions,
                    sourceUri = "builtin://agent-skills/" + fileName,
                    enabled = true,
                    createdAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun importSkill(fileName: String, markdown: String, sourceUri: String?) {
        if (fileName.isBlank()) {
            addSystemMessage(sourceUri ?: "Aura couldn't import that skill file.")
            return
        }
        modelScope.launch {
            runCatching {
                val parsed = AgentSkillParser.parse(fileName, markdown)
                skillDao.upsertSkill(
                    AgentSkillEntity(
                        id = parsed.id,
                        name = parsed.name,
                        description = parsed.description,
                        instructions = parsed.instructions,
                        sourceUri = sourceUri,
                        enabled = true,
                        createdAtEpochMillis = System.currentTimeMillis(),
                    ),
                )
                addSystemMessage("Learned '${parsed.name}'. It is stored as untrusted reference material and may be included with future requests. It cannot add tools or override Aura's privacy and confirmation rules.")
            }.onFailure { error ->
                Timber.w(error, "Unable to import Aura agent skill")
                addSystemMessage(error.message ?: "Aura couldn't import that skill.")
            }
        }
    }

    fun addSystemMessage(message: String) {
        modelScope.launch {
            chatHistoryReady.await()
            appendChatMessage(AgentChatEntry(false, message))
        }
    }

    fun clearChatHistory() {
        modelScope.launch {
            chatHistoryReady.await()
            try {
                pendingActionDao.clearPendingActions()
                messageDao.clearHistory()
                _state.update { current -> current.copy(messages = emptyList(), pendingActions = emptyList(), isProcessingPendingActions = false, isThinking = false) }
                appendChatMessage(AgentChatEntry(false, AGENT_WELCOME_MESSAGE))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.w(error, "Unable to clear local Aura chat history")
                _state.update { current -> current.copy(modelError = "Aura couldn't clear the saved chat history.") }
            }
        }
    }

    private suspend fun persistPendingActions(
        actions: List<PendingAgentAction>,
        requestMessageId: Long? = null,
        attachmentUris: List<String> = emptyList(),
    ) {
        val attachmentUrisJson = AgentAttachmentPolicy.encodeUris(attachmentUris)
        actions.filter { it.tool in AGENT_EDIT_TOOL_NAMES }.forEach { action ->
            val existing = editJobRepository.getById(action.id)
            if (existing == null) {
                check(editJobRepository.createRequested(action.id, requestMessageId, action.originalUserPrompt, attachmentUrisJson)) {
                    "Aura couldn't persist the edit request for review."
                }
                val requiresCloudApproval = action.tool == "open_video_editor"
                check(editJobRepository.markPlanned(
                    action.id,
                    JSONObject(action.arguments).put("tool", action.tool).toString(),
                    providerId = if (requiresCloudApproval) "colab-video" else null,
                    requiresCloudApproval = requiresCloudApproval,
                )) { "Aura couldn't save the edit plan for review." }
            } else {
                check(existing.stage == "PLANNED") { "This edit request is no longer awaiting approval." }
            }
        }
        val now = System.currentTimeMillis()
        pendingActionDao.replacePendingActions(
            actions.mapIndexed { index, action ->
                AgentPendingActionEntity(
                    id = action.id,
                    sequence = index,
                    tool = action.tool,
                    argumentsJson = JSONObject(action.arguments).toString(),
                    originalUserPrompt = action.originalUserPrompt,
                    createdAtEpochMillis = now,
                )
            },
        )
    }

    private fun AgentPendingActionEntity.toPendingAgentAction(): PendingAgentAction {
        val json = JSONObject(argumentsJson)
        val arguments = linkedMapOf<String, String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = json.opt(key)
            if (value is String) arguments[key] = value
        }
        return PendingAgentAction(
            id = id,
            tool = tool,
            arguments = arguments,
            originalUserPrompt = originalUserPrompt,
        )
    }

    private suspend fun restoreChatHistory() {
        try {
            val saved = messageDao.getLatestMessages(MAX_RESTORED_AGENT_MESSAGES).asReversed()
            if (saved.isNotEmpty()) {
                _state.update { current ->
                    current.copy(messages = saved.map(AgentMessageEntity::toAgentChatEntry))
                }
            } else {
                val welcome = persistChatMessage(AgentChatEntry(false, AGENT_WELCOME_MESSAGE))
                _state.update { current -> current.copy(messages = listOf(welcome)) }
            }
            val pending = pendingActionDao.getPendingActions().mapNotNull { row ->
                runCatching { row.toPendingAgentAction() }
                    .onFailure { error -> Timber.w(error, "Ignoring malformed restored Aura action") }
                    .getOrNull()
            }
            _state.update { current ->
                current.copy(
                    pendingActions = pending,
                    isProcessingPendingActions = false,
                    // Do not overwrite a prompt submitted while the history restoration job was finishing.
                    isThinking = current.isThinking || pending.isNotEmpty(),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.w(error, "Unable to restore local Aura chat history")
        }
    }

    private suspend fun appendChatMessage(message: AgentChatEntry): AgentChatEntry {
        // Complete the local Room write before exposing the message in UI state.
        val savedMessage = persistChatMessage(message)
        _state.update { current ->
            current.copy(messages = (current.messages + savedMessage).takeLast(MAX_RESTORED_AGENT_MESSAGES))
        }
        return savedMessage
    }

    suspend fun markEditJobEditorOpened(id: String, sourceContentUri: String): Boolean =
        editJobRepository.markEditorOpened(id, sourceContentUri)

    fun commitEditJob(
        id: String?,
        committedVersionContentUri: String,
        markPreviewReadyBeforeCommit: Boolean = false,
    ) {
        if (id.isNullOrBlank()) return
        modelScope.launch {
            val previewRecorded = !markPreviewReadyBeforeCommit || editJobRepository.markPreviewReady(id, committedVersionContentUri)
            if (!previewRecorded || !editJobRepository.commit(id, committedVersionContentUri)) {
                _state.update { it.copy(modelError = "The edited copy was saved, but Aura couldn't update its reviewed edit-job history.") }
            }
        }
    }

    fun cancelEditJob(id: String?) {
        if (id.isNullOrBlank()) return
        modelScope.launch { editJobRepository.cancel(id) }
    }

    fun failEditJob(id: String?, message: String) {
        if (id.isNullOrBlank()) return
        modelScope.launch { editJobRepository.fail(id, message) }
    }

    private suspend fun persistChatMessage(message: AgentChatEntry): AgentChatEntry {
        return try {
            val insertedId = messageDao.appendMessage(
                AgentMessageEntity(
                    fromUser = message.fromUser,
                    text = message.text.take(2_000),
                    createdAtEpochMillis = message.createdAtEpochMillis,
                    attachmentUrisJson = AgentAttachmentPolicy.encodeUris(message.attachmentUris),
                ),
                MAX_STORED_AGENT_MESSAGES,
            )
            message.copy(
                id = insertedId,
                text = message.text.take(2_000),
                attachmentUris = AgentAttachmentPolicy.decodeUris(AgentAttachmentPolicy.encodeUris(message.attachmentUris)),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Keep chat usable with a process-stable ephemeral key if Room is unavailable.
            Timber.w(error, "Unable to persist local Aura chat message")
            message
        }
    }

    private suspend fun updateInitialModelState() {
        val llmCompatibility = modelManager.selectedModelCompatibility()
        val selectedFile = modelManager.selectedModelFile()
        val selection = modelManager.selectedModelInfo()
        val inpaintCompatibility = modelManager.compatibility(AgentModelCatalog.INPAINTING.id)
        val inpaintAvailable = modelManager.modelFile(AgentModelCatalog.INPAINTING.id) != null
        _state.update { current ->
            current.copy(
                llmDownload = when {
                    !llmCompatibility.isSupported -> AgentDownloadState("Memory constrained", 0, llmCompatibility.reason)
                    selectedFile != null -> AgentDownloadState("Downloaded", 100)
                    else -> current.llmDownload
                },
                inpaintDownload = when {
                    inpaintCompatibility?.isSupported == false -> AgentDownloadState("Unsupported", 0, inpaintCompatibility.reason)
                    inpaintAvailable -> AgentDownloadState("Downloaded", 100)
                    else -> current.inpaintDownload
                },
                isInpaintingModelReady = inpaintAvailable,
                selectedModelName = selection.displayName,
                selectedModelSizeBytes = selection.sizeBytes,
                selectedModelIsCustom = selection.isCustom,
                selectedModelManifest = selection.manifest,
            )
        }
    }

    private suspend fun refreshSelectedModelInfo() {
        val selection = modelManager.selectedModelInfo()
        _state.update { current ->
            current.copy(
                selectedModelName = selection.displayName,
                selectedModelSizeBytes = selection.sizeBytes,
                selectedModelIsCustom = selection.isCustom,
                selectedModelManifest = selection.manifest,
            )
        }
    }

    /**
     * Loads or rotates the native conversation with a bounded history reference. LiteRT-LM 0.20.1
     * exposes the real KV-cache count, so this avoids estimating tokens from character counts.
     */
    private suspend fun prepareConversationForTurn(currentUserPrompt: String?) {
        if (conversationGateway.isReady &&
            !AgentConversationBudgetPolicy.shouldRebuild(
                conversationGateway.currentTokenCount,
                conversationGateway.hasPendingNativeToolCalls,
                rebuildAtTokens = if (_state.value.selectedModelIsCustom) {
                    AgentConversationBudgetPolicy.CUSTOM_MODEL_REBUILD_AT_TOKENS
                } else {
                    AgentConversationBudgetPolicy.REBUILD_AT_TOKENS
                },
            )
        ) return

        val recentHistory = AgentConversationBudgetPolicy.compactHistory(
            messages = _state.value.messages
                .filterNot { !it.fromUser && it.text == AGENT_WELCOME_MESSAGE }
                .map { it.fromUser to it.text },
            currentUserPrompt = currentUserPrompt,
        )
        val usedTokens = conversationGateway.currentTokenCount
        if (conversationGateway.isReady) {
            Timber.i(
                "Rebuilding local model conversation at %d/%d tokens",
                usedTokens ?: -1,
                if (_state.value.selectedModelIsCustom) AgentConversationBudgetPolicy.CUSTOM_MODEL_MAX_CONTEXT_TOKENS
                else AgentConversationBudgetPolicy.MAX_CONTEXT_TOKENS,
            )
            conversationGateway.close()
            _state.update {
                it.copy(
                    isModelReady = false,
                    isLoadingModel = false,
                    modelRuntimeStatus = "Refreshing local chat context…",
                )
            }
        }
        loadModel(systemPromptOverride = buildSystemPrompt(recentHistory))
    }

    private suspend fun loadModel(systemPromptOverride: String? = null) {
        if (conversationGateway.isReady || _state.value.isLoadingModel || _state.value.isImportingModel) return
        val compatibility = modelManager.selectedModelCompatibility()
        if (!compatibility.isSupported) {
            _state.update { current ->
                current.copy(
                    isModelReady = false,
                    isLoadingModel = false,
                    modelError = compatibility.reason ?: "The selected local model cannot be loaded on this device right now.",
                    llmDownload = AgentDownloadState("Memory constrained", 0, compatibility.reason),
                    modelRuntimeStatus = "Unloaded · waiting for memory",
                )
            }
            return
        }
        val modelFile = modelManager.selectedModelFile()
            ?: run {
                _state.update { current ->
                    current.copy(
                        isModelReady = false,
                        modelError = if (current.selectedModelIsCustom) {
                            "The imported custom model is missing or incomplete. Import it again."
                        } else {
                            "Download Qwen3.5 0.8B or import a compatible .litertlm model to enable offline chat."
                        },
                        llmDownload = if (current.selectedModelIsCustom) {
                            AgentDownloadState("Missing model", 0)
                        } else {
                            AgentDownloadState("Not downloaded", 0)
                        },
                        modelRuntimeStatus = if (current.selectedModelIsCustom) {
                            "Custom model file missing"
                        } else {
                            "Model not downloaded"
                        },
                    )
                }
                return
            }
        val selectedCustomModel = _state.value.selectedModelIsCustom
        val contextTokens = if (selectedCustomModel) {
            AgentConversationBudgetPolicy.CUSTOM_MODEL_MAX_CONTEXT_TOKENS
        } else {
            AgentConversationBudgetPolicy.MAX_CONTEXT_TOKENS
        }
        val loadStartedAtMs = SystemClock.elapsedRealtime()
        Timber.i(
            "AURA_MODEL_LIFECYCLE event=load_started custom=%s model_bytes=%d context_tokens=%d",
            selectedCustomModel,
            modelFile.length(),
            contextTokens,
        )
        PerformanceMetrics.logHeapUsage("before_agent_model_load")
        _state.update { it.copy(isLoadingModel = true, modelError = null, modelRuntimeStatus = "Loading local model…") }
        try {
            conversationGateway.initialize(
                modelPath = modelFile.absolutePath,
                cacheDir = context.cacheDir.absolutePath,
                systemPrompt = systemPromptOverride ?: buildSystemPrompt(),
                // Imported bundles have unknown compiled cache metadata; keep their conservative 2K limit.
                maxContextTokens = contextTokens,
            )
            Timber.i(
                "AURA_MODEL_LIFECYCLE event=load_completed custom=%s model_bytes=%d context_tokens=%d duration_ms=%d",
                selectedCustomModel,
                modelFile.length(),
                contextTokens,
                (SystemClock.elapsedRealtime() - loadStartedAtMs).coerceAtLeast(0L),
            )
            PerformanceMetrics.logHeapUsage("after_agent_model_load")
            _state.update { current ->
                current.copy(
                    isModelReady = true,
                    isLoadingModel = false,
                    modelError = null,
                    llmDownload = AgentDownloadState("Ready", 100),
                    modelRuntimeStatus = "Loaded · CPU · local only",
                )
            }
        } catch (error: Exception) {
            Timber.e(error, "Unable to initialize the selected local language model")
            conversationGateway.close()
            Timber.i(
                "AURA_MODEL_LIFECYCLE event=load_failed custom=%s model_bytes=%d duration_ms=%d error=%s",
                selectedCustomModel,
                modelFile.length(),
                (SystemClock.elapsedRealtime() - loadStartedAtMs).coerceAtLeast(0L),
                error.javaClass.simpleName,
            )
            PerformanceMetrics.logHeapUsage("after_agent_model_load_failure")
            _state.update { current ->
                current.copy(
                    isModelReady = false,
                    isLoadingModel = false,
                    modelError = error.message ?: "The selected local model couldn't be initialized. Verify that it is a compatible LiteRT-LM .litertlm file.",
                    llmDownload = AgentDownloadState("Load failed", 0, error.message),
                    modelRuntimeStatus = "Unloaded · initialization failed",
                )
            }
        }
    }

    private fun buildSystemPrompt(recentConversationReference: String? = null): String =
        AgentSystemPrompt.build(recentConversationReference)

    private fun WorkInfo?.toDownloadState(previous: AgentDownloadState): AgentDownloadState {
        if (this == null) return previous
        val progress = progress.getInt(AgentModelDownloadWorker.KEY_PROGRESS, 0)
        return when (state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> AgentDownloadState("Queued", progress)
            WorkInfo.State.RUNNING -> AgentDownloadState("Downloading", progress)
            WorkInfo.State.SUCCEEDED -> AgentDownloadState("Downloaded", 100)
            WorkInfo.State.FAILED -> AgentDownloadState("Failed", progress, outputData.getString(AgentModelDownloadWorker.KEY_ERROR))
            WorkInfo.State.CANCELLED -> AgentDownloadState("Cancelled", progress)
        }
    }

    override fun onCleared() {
        stopColabHealthMonitor()
        context.unregisterComponentCallbacks(memoryCallbacks)
        modelIdleUnloadJob?.cancel()
        activeTurnJob?.cancel()
        activeApprovalJob?.cancel()
        activeApprovalJob = null
        workManager.getWorkInfosForUniqueWorkLiveData("aura-local-model-${AgentModelCatalog.LOCAL_LLM.id}")
            .removeObserver(llmDownloadObserver)
        workManager.getWorkInfosForUniqueWorkLiveData("aura-local-model-${AgentModelCatalog.INPAINTING.id}")
            .removeObserver(inpaintDownloadObserver)
        modelScope.launch {
            try {
                conversationGateway.close()
            } finally {
                modelScope.cancel()
                modelDispatcher.close()
                executor.shutdown()
            }
        }
        super.onCleared()
    }
}
