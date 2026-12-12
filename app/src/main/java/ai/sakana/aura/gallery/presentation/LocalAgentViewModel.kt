package ai.sakana.aura.gallery.presentation

import android.content.Context
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.net.Uri
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import ai.sakana.aura.gallery.data.agent.AgentModelCatalog
import ai.sakana.aura.gallery.data.agent.ColabBridgeClient
import ai.sakana.aura.gallery.data.agent.ColabHealthPolicy
import ai.sakana.aura.gallery.data.agent.ColabEndpointRules
import ai.sakana.aura.gallery.data.agent.ColabBridgeCredentialStore
import ai.sakana.aura.gallery.data.agent.AgentModelManager
import ai.sakana.aura.gallery.data.agent.AgentModelDownloadWorker
import ai.sakana.aura.gallery.data.agent.AgentConversationGateway
import ai.sakana.aura.gallery.data.agent.AgentConversationOrchestrator
import ai.sakana.aura.gallery.data.agent.AgentConversationRuntime
import ai.sakana.aura.gallery.data.agent.AgentPreferencesStore
import ai.sakana.aura.gallery.data.local.AgentSkillDao
import ai.sakana.aura.gallery.data.local.AgentMemoryDao
import ai.sakana.aura.gallery.data.local.AgentMemoryEntity
import ai.sakana.aura.gallery.data.local.AgentSkillEntity
import ai.sakana.aura.gallery.data.local.AgentMessageDao
import ai.sakana.aura.gallery.data.local.AgentMessageEntity
import ai.sakana.aura.gallery.data.local.AgentPendingActionDao
import ai.sakana.aura.gallery.data.local.AgentPendingActionEntity
import ai.sakana.aura.gallery.domain.agent.AgentSkillParser
import ai.sakana.aura.gallery.domain.agent.AgentMemoryPolicy
import ai.sakana.aura.gallery.domain.agent.AgentResponseStyle
import ai.sakana.aura.gallery.domain.agent.AgentResponseTruthPolicy
import ai.sakana.aura.gallery.domain.agent.AgentLocalCommandRouter
import ai.sakana.aura.gallery.domain.agent.AgentMessageStreamDecoder
import ai.sakana.aura.gallery.domain.model.MediaItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
private const val MAX_STORED_AGENT_MESSAGES = 500
private val nextEphemeralAgentMessageId = AtomicLong(-1L)
private const val AGENT_WELCOME_MESSAGE = "Hi, I’m Aura. The Qwen chat model powers private on-device conversations and gallery actions. Object, text and watermark removal uses the separate LaMa image model in AI Erase; it works with a reviewed mask and saves a new copy."
data class AgentChatEntry(
    val fromUser: Boolean,
    val text: String,
    val id: Long = nextEphemeralAgentMessageId.getAndDecrement(),
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
)

internal fun AgentMessageEntity.toAgentChatEntry(): AgentChatEntry = AgentChatEntry(
    id = id,
    fromUser = fromUser,
    text = text,
    createdAtEpochMillis = createdAtEpochMillis,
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
    private val colabBridgeClient: ColabBridgeClient,
    conversationRuntime: AgentConversationRuntime,
) : ViewModel() {
    private val conversationGateway = AgentConversationGateway(conversationRuntime)
    private val conversationOrchestrator = AgentConversationOrchestrator(streamPrompt = ::streamModelMessage, sendPrompt = ::sendModelMessage)
    private var activeTurnJob: Job? = null
    private var modelIdleUnloadJob: Job? = null
    @Volatile private var unloadAfterCurrentTurn = false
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
                unloadAfterCurrentTurn = true
                if (!_state.value.isGeneratingResponse) requestModelUnload("App moved to the background.")
            }
            if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL && _state.value.isGeneratingResponse) {
                activeTurnJob?.cancel()
            }
        }

        @Deprecated("Android no longer dispat