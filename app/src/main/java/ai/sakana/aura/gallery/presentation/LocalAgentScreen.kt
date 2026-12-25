package ai.sakana.aura.gallery.presentation

import android.net.Uri
import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.rememberCoroutineScope
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.data.agent.AgentModelCatalog
import ai.sakana.aura.gallery.domain.agent.AgentSkillParser
import ai.sakana.aura.gallery.data.local.AgentEditJobEntity
import ai.sakana.aura.gallery.domain.agent.AgentAttachmentPolicy
import ai.sakana.aura.gallery.domain.model.MediaItem
import java.io.Reader
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalAgentScreen(
    state: LocalAgentUiState,
    itemCount: Int,
    availableMedia: List<MediaItem>,
    activeMedia: MediaItem?,
    onBack: () -> Unit,
    onClearMediaContext: () -> Unit,
    hasMediaAccess: Boolean,
    recognitionRunning: Boolean,
    duplicateScanRunning: Boolean,
    onSendMessage: (String, MediaItem?, List<MediaItem>) -> Unit,
    onStopResponse: () -> Unit,
    onClearHistory: () -> Unit,
    onDownloadTextModel: () -> Unit,
    onLoadTextModel: () -> Unit,
    onUnloadTextModel: () -> Unit,
    onAgentExit: () -> Unit,
    onDownloadInpaintingModel: () -> Unit,
    onImportSkill: (String, String, String?) -> Unit,
    onApproveActions: () -> Unit,
    onDismissActions: () -> Unit,
    onOpenEditResult: (AgentEditJobEntity) -> Unit,
    onShareEditResult: (AgentEditJobEntity) -> Unit,
    onRetryEditJob: (AgentEditJobEntity) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val threadListState = rememberLazyListState()
    var threadScrollState by remember { mutableStateOf(AgentThreadScrollState()) }
    val userScrollConnection = remember(threadListState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    val layout = threadListState.layoutInfo
                    val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
                    threadScrollState = AgentThreadScrollPolicy.onScroll(
                        lastVisibleIndex = lastVisible,
                        totalItems = layout.totalItemsCount,
                        current = threadScrollState,
                    )
                }
                return Offset.Zero
            }
        }
    }
    val context = LocalContext.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val scope = rememberCoroutineScope()
    var skillImportError by remember { mutableStateOf<String?>(null) }
    var confirmClearChat by remember { mutableStateOf(false) }
    var showAgentSettings by remember { mutableStateOf(false) }
    var showMediaAttachmentPicker by remember { mutableStateOf(false) }
    var selectedAttachmentUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var attachmentSelectionError by remember { mutableStateOf<String?>(null) }
    val draftAttachments = AgentAttachmentPolicy.sanitize(availableMedia.filter { it.contentUri in selectedAttachmentUris })
    val agentSettingsSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val latestAgentPlan = state.operationJobs.firstOrNull { it.agentSteps.isNotEmpty() }
    var pendingLargeSkillUri by remember { mutableStateOf<Uri?>(null) }
    var pendingLargeSkillSize by remember { mutableStateOf<Long?>(null) }

    DisposableEffect(Unit) {
        onDispose { onAgentExit() }
    }

    suspend fun importSkillUri(uri: Uri) {
        val imported = withContext(Dispatchers.IO) {
            runCatching {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    readSkillContentBounded(reader, AgentSkillParser.MAX_SKILL_LENGTH)
                } ?: error("Aura couldn't read that skill file.")
                val fileName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "imported-skill.md"
                Triple(fileName, content, uri.toString())
            }
        }
        imported.onSuccess { (name, text, source) ->
            skillImportError = null
            onImportSkill(name, text, source)
        }.onFailure { error ->
            skillImportError = error.message ?: "Aura couldn't import that skill file."
        }
    }

    val skillPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val sizeBytes = withContext(Dispatchers.IO) { readSkillDocumentSize(context, uri) }
                if (skillFileRequiresSizeWarning(sizeBytes)) {
                    pendingLargeSkillUri = uri
                    pendingLargeSkillSize = sizeBytes
                } else {
                    importSkillUri(uri)
                }
            }
        }
    }

    fun submit(raw: String) {
        val command = raw.trim()
        val attachments = draftAttachments
        val canSubmitPrompt = AgentComposerSubmissionPolicy.canSubmitPrompt(
            prompt = command,
            isModelReady = state.isModelReady,
            isThinking = state.isThinking,
            hasCurrentVideo = activeMedia?.isVideo == true,
        )
        val canSubmitAttachments = attachments.isNotEmpty() && state.isModelReady && !state.isThinking
        if ((command.isNotEmpty() && canSubmitPrompt) || canSubmitAttachments) {
            val message = command.ifBlank {
                "I attached ${attachments.size} gallery items. Explain which Aura actions can use these local file references."
            }
            onSendMessage(message, activeMedia, attachments)
            draft = ""
            selectedAttachmentUris = emptySet()
            attachmentSelectionError = null
        }
    }

    LaunchedEffect(state.messages.lastOrNull()?.id, state.isThinking, state.isLoadingModel, state.modelError) {
        val isBusy = state.isThinking || state.isLoadingModel
        val hasError = !state.modelError.isNullOrBlank()
        val expectedItems = 1 + state.messages.size + (if (isBusy) 1 else 0) + (if (hasError) 1 else 0)
        val lastItem = snapshotFlow { threadListState.layoutInfo.totalItemsCount }
            .first { it >= expectedItems } - 1
        if (threadScrollState.isPinned) {
            if (lastItem >= 0) threadListState.animateScrollToItem(lastItem)
        } else {
            threadScrollState = AgentThreadScrollPolicy.onAppend(threadScrollState)
        }
    }
    LaunchedEffect(state.streamingMessage, threadScrollState.isPinned) {
        if (state.streamingMessage != null && threadScrollState.isPinned) {
            val last = (threadListState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            threadListState.animateScrollToItem(last)
        }
    }
    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to gallery", tint = AuraTokens.PaperMuted)
            }
            Surface(shape = CircleShape, color = AuraTokens.Surface2, modifier = Modifier.size(34.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(19.dp))
                }
            }
            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                Text("Aura Agent", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 21.sp)
                Text("Private · on device", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp)
            }
            TextButton(onClick = { showAgentSettings = true }) {
                Text("SETTINGS", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
            }
        }
        if (activeMedia != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${if (activeMedia.isVideo) "VIDEO" else "PHOTO"} · ${activeMedia.displayName ?: "Untitled"}",
                    modifier = Modifier.weight(1f),
                    color = AuraTokens.Safelight,
                    fontFamily = JetBrainsMono,
                    fontSize = 8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = onClearMediaContext) {
                    Text("REMOVE", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                }
            }
        }

        if (state.pendingActions.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                color = AuraTokens.Surface1,
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.Safelight.copy(alpha = 0.65f)),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "ACTION REVIEW · ${state.pendingActions.size}",
                        color = AuraTokens.Safelight,
                        fontFamily = JetBrainsMono,
                        fontSize = 9.sp,
                    )
                    Text(
                        "Aura proposed these gallery actions for: ${state.pendingActions.first().originalUserPrompt}",
                        color = AuraTokens.Paper,
                        fontFamily = Manrope,
                        fontSize = 11.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(max = 132.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.pendingActions.forEach { action ->
                            val details = action.arguments.entries.joinToString(" · ") { (key, value) ->
                                "${key.replace('_', ' ')}: ${value.take(72)}"
                            }
                            Text(
                                "• ${action.tool.replace('_', ' ')}${if (details.isBlank()) "" else " · $details"}",
                                color = AuraTokens.PaperMuted,
                                fontFamily = Manrope,
                                fontSize = 10.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        "Nothing runs until you approve. Unapproved actions stay here if Aura closes or restarts.",
                        color = AuraTokens.PaperFaint,
                        fontFamily = Manrope,
                        fontSize = 9.sp,
                        lineHeight = 13.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = onApproveActions,
                            enabled = !state.isProcessingPendingActions,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AuraTokens.Safelight,
                                contentColor = AuraTokens.Void,
                                disabledContainerColor = AuraTokens.Surface3,
                                disabledContentColor = AuraTokens.PaperFaint,
                            ),
                        ) {
                            if (state.isProcessingPendingActions) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Text("APPROVE & RUN", fontFamily = JetBrainsMono, fontSize = 9.sp)
                            }
                        }
                        TextButton(
                            onClick = onDismissActions,
                            enabled = !state.isProcessingPendingActions,
                        ) {
                            Text("DISCARD", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp)
                        }
                    }
                }
            }
        }

        latestAgentPlan?.let { plan ->
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                color = AuraTokens.Surface1,
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.PaperFaint.copy(alpha = 0.24f)),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val finished = plan.agentSteps.count { it.status.isFinished }
                    val fraction = finished.toFloat() / plan.agentSteps.size.coerceAtLeast(1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "PLAN PROGRESS",
                            modifier = Modifier.weight(1f),
                            color = AuraTokens.Safelight,
                            fontFamily = JetBrainsMono,
                            fontSize = 8.sp,
                        )
                        Text(
                            finished.toString() + "/" + plan.agentSteps.size + " · " + plan.status.name.replace('_', ' '),
                            color = AuraTokens.PaperMuted,
                            fontFamily = JetBrainsMono,
                            fontSize = 8.sp,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = AuraTokens.Safelight,
                        trackColor = AuraTokens.Surface3,
                    )
                    plan.agentSteps.forEach { step ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                (step.sequence + 1).toString() + ". " + step.tool.replace('_', ' '),
                                modifier = Modifier.weight(1f),
                                color = AuraTokens.Paper,
                                fontFamily = Manrope,
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                step.status.name.replace('_', ' '),
                                color = when (step.status.name) {
                                    "FAILED", "INTERRUPTED" -> MaterialTheme.colorScheme.error
                                    "SUCCEEDED", "EDITOR_HANDOFF", "CONFIRMATION_REQUIRED" -> AuraTokens.Safelight
                                    else -> AuraTokens.PaperMuted
                                },
                                fontFamily = JetBrainsMono,
                                fontSize = 7.sp,
                            )
                        }
                    }
                }
            }
        }

        AgentThread(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            listState = threadListState,
            scrollConnection = userScrollConnection,
            messages = state.messages,
            editJobs = state.editJobs,
            onOpenEditResult = onOpenEditResult,
            onShareEditResult = onShareEditResult,
            onRetryEditJob = onRetryEditJob,
            streamingMessage = state.streamingMessage,
            isThinking = state.isThinking && state.pendingActions.isEmpty(),
            isLoadingModel = state.isLoadingModel,
            isRetrying = state.isRetrying,
            errorMessage = state.modelError,
            scrollState = threadScrollState,
            onJumpToLatest = {
                threadScrollState = AgentThreadScrollPolicy.onJumpToLatest()
                scope.launch {
                    val last = (threadListState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                    threadListState.animateScrollToItem(last)
                }
            },
            headerContent = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "CONVERSATION",
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
                        color = AuraTokens.PaperFaint,
                        fontFamily = JetBrainsMono,
                        fontSize = 8.sp,
                        letterSpacing = 0.8.sp,
                    )
                    state.editJobs
                        .filter { it.requestMessageId == null && it.stage !in setOf("COMMITTED", "DISCARDED", "CANCELLED") }
                        .take(3)
                        .forEach { job ->
                            Surface(color = AuraTokens.Surface1, shape = RoundedCornerShape(10.dp)) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("EDIT JOB", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                                        Spacer(Modifier.weight(1f))
                                        Text(job.stage.replace('_', ' '), color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                                    }
                                    Text(
                                        job.requestText,
                                        color = AuraTokens.Paper,
                                        fontFamily = Manrope,
                                        fontSize = 10.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    job.errorMessage?.let { error ->
                                        Text(error, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                }
            }
        )

        AgentComposer(
            state = state,
            draft = draft,
            attachments = draftAttachments,
            onDraftChange = { draft = it },
            onSubmit = ::submit,
            onStopResponse = onStopResponse,
            onAddAttachment = { showMediaAttachmentPicker = true; attachmentSelectionError = null },
            onRemoveAttachment = { uri -> selectedAttachmentUris = selectedAttachmentUris - uri },
            canSubmitWithoutModel = { prompt ->
                AgentComposerSubmissionPolicy.canSubmitPrompt(
                    prompt = prompt,
                    isModelReady = false,
                    isThinking = false,
                    hasCurrentVideo = activeMedia?.isVideo == true,
                )
            },
        )
    }
    if (showAgentSettings) {
        ModalBottomSheet(
            onDismissRequest = { showAgentSettings = false },
            sheetState = agentSettingsSheetState,
            containerColor = AuraTokens.Surface1,
            contentColor = AuraTokens.Paper,
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Agent settings", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 24.sp)
                Text(
                    (if (hasMediaAccess) "$itemCount media items · ${if (recognitionRunning) "analysis running" else "analysis idle"} · ${if (duplicateScanRunning) "scan running" else "scan idle"}"
                    else "Media access is off"),
                    color = AuraTokens.PaperMuted,
                    fontFamily = Manrope,
                    fontSize = 10.sp,
                )
                Text("LOCAL MODELS", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 9.sp)
                Text(
                    "Compatible custom .litertlm files up to 4 GB can be imported. Aura requires about 1.5× the model size in available RAM; a 3 GB model needs roughly 4.3 GB free. LiteRT-LM currently runs on CPU, so load time and speed depend on the device. Chat stays loaded until you unload it. LaMa opens for an erase job and releases its session when that job finishes.",
                    color = AuraTokens.PaperMuted,
                    fontFamily = Manrope,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    CompactModelStatus(
                        modifier = Modifier.weight(1f),
                        name = ("CHAT · " + state.selectedModelName.uppercase(Locale.ROOT)).take(25),
                        size = if (state.selectedModelSizeBytes > 0L) {
                            String.format(Locale.ROOT, "%.0f MB", state.selectedModelSizeBytes / (1024.0 * 1024.0))
                        } else {
                            AgentModelCatalog.LOCAL_LLM.approximateSizeLabel
                        },
                        status = state.llmDownload.status,
                        progress = state.llmDownload.progress,
                        error = state.llmDownload.error,
                        ready = state.isModelReady,
                        loading = state.isLoadingModel,
                        actionLabel = when {
                            state.isModelReady -> "UNLOAD"
                            state.selectedModelIsCustom || state.llmDownload.status in setOf("Downloaded", "Load failed", "Memory constrained") -> "LOAD"
                            state.llmDownload.status in setOf("Failed", "Cancelled") -> "RETRY"
                            else -> "GET"
                        },
                        onAction = when {
                            state.isModelReady -> onUnloadTextModel
                            state.selectedModelIsCustom || state.llmDownload.status in setOf("Downloaded", "Load failed", "Memory constrained") -> onLoadTextModel
                            else -> onDownloadTextModel
                        },
                    )
                    CompactModelStatus(
                        modifier = Modifier.weight(1f),
                        name = "IMAGE EDIT · LaMa",
                        size = AgentModelCatalog.INPAINTING.approximateSizeLabel,
                        status = state.inpaintDownload.status,
                        progress = state.inpaintDownload.progress,
                        error = state.inpaintDownload.error,
                        ready = state.isInpaintingModelReady,
                        loading = state.inpaintDownload.status == "Downloading",
                        actionLabel = when {
                            state.isInpaintingModelReady -> ""
                            state.inpaintDownload.status in setOf("Failed", "Cancelled", "Unable to start") -> "RETRY"
                            else -> "GET"
                        },
                        onAction = onDownloadInpaintingModel,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(shape = RoundedCornerShape(50), color = AuraTokens.Safelight.copy(alpha = 0.10f)) {
                        Text("PRIVATE WORKSPACE", Modifier.padding(horizontal = 10.dp, vertical = 7.dp), color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                    Surface(shape = RoundedCornerShape(50), color = AuraTokens.Surface3) {
                        Text("ACTIONS REQUIRE APPROVAL", Modifier.padding(horizontal = 10.dp, vertical = 7.dp), color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("${state.installedSkills} learned skill(s)", color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 13.sp)
                        Text("Import a skill file to teach Aura a reusable workflow.", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp)
                    }
                    TextButton(onClick = {
                        skillImportError = null
                        skillPicker.launch(arrayOf("text/markdown", "text/plain", "text/*"))
                    }) {
                        Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.padding(end = 4.dp))
                        Text("LEARN SKILL", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                }
                skillImportError?.let { error ->
                    Text(error, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 14.sp)
                }
                TextButton(
                    onClick = { showAgentSettings = false; confirmClearChat = true },
                    enabled = state.messages.size > 1 && !state.isThinking,
                ) { Text("CLEAR CHAT HISTORY", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp) }
            }
        }
    }
    if (showMediaAttachmentPicker) {
        ModalBottomSheet(
            onDismissRequest = { showMediaAttachmentPicker = false; attachmentSelectionError = null },
            containerColor = AuraTokens.Surface1,
            contentColor = AuraTokens.Paper,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Attach gallery media", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 23.sp)
                Text(
                    "Choose up to ${AgentAttachmentPolicy.MAX_ATTACHMENTS} accessible photos or videos. Aura stores these references in chat; its local text model cannot inspect pixels or video frames.",
                    color = AuraTokens.PaperMuted,
                    fontFamily = Manrope,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                )
                if (availableMedia.isEmpty()) {
                    Text("No accessible gallery items are available to attach.", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 11.sp)
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(availableMedia.take(300), key = MediaItem::contentUri) { media ->
                            val selected = media.contentUri in selectedAttachmentUris
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        attachmentSelectionError = null
                                        selectedAttachmentUris = if (selected) {
                                            selectedAttachmentUris - media.contentUri
                                        } else if (selectedAttachmentUris.size >= AgentAttachmentPolicy.MAX_ATTACHMENTS) {
                                            attachmentSelectionError = "You can attach up to ${AgentAttachmentPolicy.MAX_ATTACHMENTS} items per message."
                                            selectedAttachmentUris
                                        } else {
                                            selectedAttachmentUris + media.contentUri
                                        }
                                    }.padding(horizontal = 7.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = selected,
                                    onCheckedChange = { checked ->
                                        attachmentSelectionError = null
                                        selectedAttachmentUris = when {
                                            !checked -> selectedAttachmentUris - media.contentUri
                                            selectedAttachmentUris.size >= AgentAttachmentPolicy.MAX_ATTACHMENTS -> {
                                                attachmentSelectionError = "You can attach up to ${AgentAttachmentPolicy.MAX_ATTACHMENTS} items per message."
                                                selectedAttachmentUris
                                            }
                                            else -> selectedAttachmentUris + media.contentUri
                                        }
                                    },
                                )
                                AgentAttachmentThumbnail(media, Modifier.size(48.dp))
                                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text(
                                        media.displayName ?: "Untitled media",
                                        color = AuraTokens.Paper,
                                        fontFamily = Manrope,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${if (media.isVideo) "VIDEO" else "PHOTO"} · ${media.width}×${media.height}" +
                                            if (media.isVideo) " · ${media.durationMillis / 1_000L}s" else "",
                                        color = AuraTokens.PaperFaint,
                                        fontFamily = JetBrainsMono,
                                        fontSize = 8.sp,
                                    )
                                }
                            }
                        }
                    }
                }
                attachmentSelectionError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 10.sp)
                }
                Button(
                    onClick = { showMediaAttachmentPicker = false; attachmentSelectionError = null },
                    enabled = selectedAttachmentUris.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("ADD ${draftAttachments.size} ITEMS")
                }
            }
        }
    }
    if (pendingLargeSkillUri != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingLargeSkillUri = null; pendingLargeSkillSize = null },
            title = { Text("Large skill file") },
            text = {
                val sizeLabel = pendingLargeSkillSize?.let { " (${it / 1024} KB)" }.orEmpty()
                Text("This skill file is larger than about 20 KB$sizeLabel. Aura still enforces the 20,000-character import limit. Continue and validate the file?", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 12.sp)
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingLargeSkillUri
                    pendingLargeSkillUri = null
                    pendingLargeSkillSize = null
                    if (uri != null) scope.launch { importSkillUri(uri) }
                }) { Text("IMPORT ANYWAY") }
            },
            dismissButton = {
                TextButton(onClick = { pendingLargeSkillUri = null; pendingLargeSkillSize = null }) { Text("CANCEL") }
            },
        )
    }
    if (confirmClearChat) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClearChat = false },
            title = { Text("Clear local chat history?") },
            text = { Text("This removes the saved Aura Agent conversation from this device. It does not change your photos, edits or learned skills.") },
            confirmButton = {
                TextButton(onClick = { confirmClearChat = false; onClearHistory() }) { Text("CLEAR CHAT") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearChat = false }) { Text("CANCEL") }
            },
        )
    }
}

@Composable
private fun CompactModelStatus(
    modifier: Modifier,
    name: String,
    size: String,
    status: String,
    progress: Int,
    error: String?,
    ready: Boolean,
    loading: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(9.dp))
            .background(AuraTokens.Surface2)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            name,
            color = AuraTokens.Paper,
            fontFamily = JetBrainsMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 8.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                size + " · " + when {
                    ready -> "READY"
                    loading -> "LOADING"
                    else -> status.uppercase()
                },
                modifier = Modifier.weight(1f),
                color = AuraTokens.PaperFaint,
                fontFamily = JetBrainsMono,
                fontSize = 7.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!loading && status != "Unsupported" && actionLabel.isNotBlank()) {
                androidx.compose.material3.TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp),
                ) {
                    Text(actionLabel, color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 7.sp)
                }
            }
        }
        if (loading || status == "Downloading") {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0, 100) / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = AuraTokens.Safelight,
                trackColor = AuraTokens.Surface3,
            )
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Reads at most maxChars + 1 characters so oversized imports are rejected without loading them fully. */
internal fun readSkillContentBounded(reader: Reader, maxChars: Int): String {
    require(maxChars >= 0) { "The skill size limit cannot be negative." }
    val content = StringBuilder(minOf(maxChars, 4_096))
    val buffer = CharArray(4_096)
    while (content.length <= maxChars) {
        val remaining = maxChars + 1 - content.length
        val count = reader.read(buffer, 0, minOf(buffer.size, remaining))
        if (count < 0) break
        if (count == 0) continue
        content.append(buffer, 0, count)
        require(content.length <= maxChars) {
            "Skill files must contain ${String.format(Locale.US, "%,d", maxChars)} characters or fewer. Nothing was imported."
        }
    }
    return content.toString()
}


private const val SKILL_SIZE_WARNING_BYTES = 20L * 1024L

internal fun skillFileRequiresSizeWarning(sizeBytes: Long?): Boolean =
    sizeBytes != null && sizeBytes > SKILL_SIZE_WARNING_BYTES

private fun readSkillDocumentSize(context: Context, uri: Uri): Long? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (sizeColumn < 0 || cursor.isNull(sizeColumn)) null else cursor.getLong(sizeColumn)
    }

internal const val COLAB_NOTEBOOK_URL = "https://colab.research.google.com/github/samredwings/Aura-AI-Gallery/blob/main/tools/colab/aura_colab_bridge.ipynb"
