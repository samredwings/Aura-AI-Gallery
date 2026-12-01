package ai.sakana.aura.gallery.presentation

import android.content.Context
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import ai.sakana.aura.gallery.data.agent.AgentModelCatalog
import ai.sakana.aura.gallery.data.agent.AgentModelManager
import ai.sakana.aura.gallery.data.agent.AgentModelDownloadWorker
import ai.sakana.aura.gallery.data.agent.AgentConversationGateway
import ai.sakana.aura.gallery.data.agent.AgentConversationOrchestrator
import ai.sakana.aura.gallery.data.agent.AgentConversationRuntime
import ai.sakana.aura.gallery.data.local.AgentSkillDao
import ai.sakana.aura.gallery.data.local.AgentSkillEntity
import ai.sakana.aura.gallery.data.local.AgentMessageDao
import ai.sakana.aura.gallery.data.local.AgentMessageEntity
import ai.sakana.aura.gallery.domain.agent.AgentSkillParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.Executors
import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel

private const val MAX_RESTORED_AGENT_MESSAGES = 100
private const val MAX_STORED_AGENT_MESSAGES = 500
private const val AGENT_WELCOME_MESSAGE = "Hi, I’m Aura. The Qwen chat model powers private on-device conversations and gallery actions. Object, text and watermark removal uses the separate LaMa image model in AI Erase; it works with a reviewed mask and saves a new copy."

data class AgentChatEntry(val fromUser: Boolean, val text: String)
data class PendingAgentAction(
    val id: Int,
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
    val isRetrying: Boolean = false,
    val modelError: String? = null,
    val llmDownload: AgentDownloadState = AgentDownloadState(),
    val inpaintDownload: AgentDownloadState = AgentDownloadState(),
    val pendingActions: List<PendingAgentAction> = emptyList(),
    val installedSkills: Int = 0,
)

@HiltViewModel
class LocalAgentViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelManager: AgentModelManager,
    private val skillDao: AgentSkillDao,
    private val messageDao: AgentMessageDao,
    conversationRuntime: AgentConversationRuntime,
) : ViewModel() {
    private val conversationGateway = AgentConversationGateway(conversationRuntime)
    private val conversationOrchestrator = AgentConversationOrchestrator(::sendModelMessage)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "aura-local-llm").apply { priority = Thread.NORM_PRIORITY - 1 }
    }
    private val modelDispatcher: ExecutorCoroutineDispatcher = executor.asCoroutineDispatcher()
    private val modelScope = CoroutineScope(SupervisorJob() + modelDispatcher)
    private val workManager = WorkManager.getInstance(context)

    private var nextActionId = 1
    private val _state = MutableStateFlow(LocalAgentUiState())
    val state: StateFlow<LocalAgentUiState> = _state.asStateFlow()
    private val chatHistoryReady = CompletableDeferred<Unit>()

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
    }

    init {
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
        updateInitialModelState()
        modelScope.launch {
            skillDao.observeSkills().collect { skills -> _state.update { it.copy(installedSkills = skills.size) } }
        }
        if (modelManager.modelFile(AgentModelCatalog.LOCAL_LLM.id) != null) {
            modelScope.launch { loadModel() }
        }
    }

    fun downloadTextModel() {
        runCatching { modelManager.startDownload(AgentModelCatalog.LOCAL_LLM.id) }
            .onFailure { error -> _state.update { it.copy(modelError = error.message ?: "Unable to start model download") } }
            .onSuccess { _state.update { it.copy(llmDownload = AgentDownloadState("Queued", 0)) } }
    }

    fun downloadInpaintingModel() {
        runCatching { modelManager.startDownload(AgentModelCatalog.INPAINTING.id) }
            .onFailure { error -> _state.update { it.copy(inpaintDownload = AgentDownloadState("Unable to start", 0, error.message)) } }
            .onSuccess { _state.update { it.copy(inpaintDownload = AgentDownloadState("Queued", 0)) } }
    }

    fun sendMessage(prompt: String) {
        val trimmed = prompt.trim().take(1_000)
        if (trimmed.isBlank() || _state.value.isThinking) return
        _state.update { current ->
            current.copy(pendingActions = emptyList(), isThinking = true, modelError = null)
        }
        modelScope.launch {
            try {
                chatHistoryReady.await()
                appendChatMessage(AgentChatEntry(true, trimmed))
                if (!conversationGateway.isReady) loadModel()
                if (!conversationGateway.isReady) {
                    error("Download the local text model before starting a conversation.")
                }
                val enabledSkills = skillDao.getEnabledSkills()
                val parsed = conversationOrchestrator.respondToUserPrompt(
                    userPrompt = trimmed,
                    skills = enabledSkills.map { it.name to it.instructions },
                )
                val actions = parsed.actions.map { action ->
                    PendingAgentAction(nextActionId++, action.tool, action.arguments, trimmed)
                }
                if (parsed.message.isNotBlank()) appendChatMessage(AgentChatEntry(false, parsed.message))
                _state.update { current ->
                    current.copy(pendingActions = actions, isThinking = actions.isNotEmpty())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "Local Aura agent request failed")
                appendChatMessage(AgentChatEntry(false, error.message ?: "The local model could not answer this request."))
                _state.update { current ->
                    current.copy(isThinking = false, modelError = error.message ?: "Local model error")
                }
            }
        }
    }

    fun provideToolResults(results: List<Pair<String, String>>, originalPrompt: String) {
        if (results.isEmpty() || (_state.value.isThinking && _state.value.pendingActions.isEmpty())) return
        _state.update { it.copy(isThinking = true, pendingActions = emptyList()) }
        modelScope.launch {
            try {
                chatHistoryReady.await()
                val parsed = conversationOrchestrator.continueAfterToolResults(
                    results = results,
                    originalUserPrompt = originalPrompt,
                )
                val actions = parsed.actions.map { action ->
                    PendingAgentAction(nextActionId++, action.tool, action.arguments, originalPrompt)
                }
                if (parsed.message.isNotBlank()) appendChatMessage(AgentChatEntry(false, parsed.message))
                _state.update { current ->
                    current.copy(pendingActions = actions, isThinking = actions.isNotEmpty())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "Local Aura tool-result continuation failed")
                appendChatMessage(AgentChatEntry(false, error.message ?: "The local model couldn't process the tool result."))
                _state.update { current -> current.copy(isThinking = false) }
            }
        }
    }


    /**
     * Retries once after rebuilding a failed LiteRT conversation. User/tool messages are kept
     * local and the original prompt is reused; non-model failures are never retried.
     */
    private suspend fun sendModelMessage(prompt: String): String {
        if (!conversationGateway.isReady) error("The local conversation is not ready.")
        var retryStarte