package ai.sakana.aura.gallery.presentation

import android.net.Uri
import android.content.Intent
import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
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
import java.io.Reader
import java.util.Locale

@Composable
internal fun LocalAgentScreen(
    state: LocalAgentUiState,
    itemCount: Int,
    hasMediaAccess: Boolean,
    recognitionRunning: Boolean,
    duplicateScanRunning: Boolean,
    onSendMessage: (String) -> Unit,
    onStopResponse: () -> Unit,
    onClearHistory: () -> Unit,
    onDownloadTextModel: () -> Unit,
    onDownloadInpaintingModel: () -> Unit,
    onImportSkill: (String, String, String?) -> Unit,
    onApproveActions: () -> Unit,
    onDismissActions: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    var colabUrl by remember(state.colabUrl) { mutableStateOf(state.colabUrl) }
    var colabToken by remember { mutableStateOf("") }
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
    val colabViewModel: LocalAgentViewModel = hiltViewModel()
    val scope = rememberCoroutineScope()
    var skillImportError by remember { mutableStateOf<String?>(null) }
    var confirmClearChat by remember { mutableStateOf(false) }
    var pendingLargeSkillUri by remember { mutableStateOf<Uri?>(null) }
    var pendingLargeSkillSize by remember { mutableStateOf<Long?>(null) }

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
        if (command.isNotEmpty() && !state.isThinking && state.isModelReady) {
            onSendMessage(command)
            draft = ""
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
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            color = AuraTokens.Surface1,
            shape = RoundedCornerShape(18.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.Hairline),
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = AuraTokens.Surface2, modifier = Modifier.size(42.dp)) {
                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(21.dp))
                    }
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("Aura Agent", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 28.sp)
                    Text("Your private, on-device gallery assistant", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp)
                }
                TextButton(
                    onClick = { confirmClearChat = true },
                    enabled = state.messages.size > 1 && !state.isThinking,
                ) { Text("CLEAR", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (hasMediaAccess) "$itemCount media items" else "Media access is off", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp)
                Text("${if (recognitionRunning) "ANALYSIS RUNNING" else "ANALYSIS IDLE"} · ${if (duplicateScanRunning) "SCAN RUNNING" else "SCAN IDLE"}", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
            }
            ModelStatusRow(
                name = "Private chat · ${AgentModelCatalog.LOCAL_LLM.displayName}",
                size = AgentModelCatalog.LOCAL_LLM.approximateSizeLabel,
                status = state.llmDownload.status,
                progress = state.llmDownload.progress,
                error = state.llmDownload.error,
                ready = state.isModelReady,
                loading = state.isLoadingModel,
                actionLabel = if (state.llmDownload.status == "Failed" || state.llmDownload.status == "Cancelled") "RETRY" else "DOWNLOAD",
                onAction = onDownloadTextModel,
            )
            if (!state.isModelReady && !state.isLoadingModel) {
                Text("Qwen powers chat and gallery actions. LaMa is a separate image-editing model for local object removal.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                Surface(shape = RoundedCornerShape(50), color = AuraTokens.Safelight.copy(alpha = 0.10f)) {
                    Text("PRIVATE WORKSPACE", Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 7.sp)
                }
                Surface(shape = RoundedCornerShape(50), color = AuraTokens.Surface3) {
                    Text("ACTIONS REQUIRE APPROVAL", Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 7.sp)
                }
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

        AgentThread(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            listState = threadListState,
            scrollConnection = userScrollConnection,
            messages = state.messages,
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
                    Surface(
                modifier = Modifier.fillMaxWidth(),
                color = AuraTokens.Surface1,
                shape = RoundedCornerShape(18.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.Hairline),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, tint = AuraTokens.Safelight)
                        Column(Modifier.weight(1f).padding(start = 9.dp)) {
                            Text("GOOGLE COLAB GPU", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 10.sp)
                            Text("Use your own Google account and temporary GPU session", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp)
                        }
                        Text(if (state.colabConnected) "CONNECTED" else "OPTIONAL", color = if (state.colabConnected) AuraTokens.Safelight else AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                    Text("1. Open the Aura Colab notebook, select Runtime → Change runtime type → GPU, then run its setup cell.", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp)
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, COLAB_NOTEBOOK_URL.toUri())) }
                    }) { Text("OPEN GOOGLE COLAB NOTEBOOK ↗", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                    OutlinedTextField(
                        value = colabUrl,
                        onValueChange = { colabUrl = it.take(300) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Colab tunnel HTTPS URL") },
                        placeholder = { Text("https://xxxx.trycloudflare.com") },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, color = AuraTokens.Paper),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AuraTokens.Safelight, unfocusedBorderColor = AuraTokens.Hairline, focusedLabelColor = AuraTokens.Safelight, unfocusedLabelColor = AuraTokens.PaperFaint),
                    )
                    OutlinedTextField(
                        value = colabToken,
                        onValueChange = { colabToken = it.take(256) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(if (state.colabConfigured) "Access token (saved token used if blank)" else "Colab access token") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, color = AuraTokens.Paper),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AuraTokens.Safelight, unfocusedBorderColor = AuraTokens.Hairline, focusedLabelColor = AuraTokens.Safelight, unfocusedLabelColor = AuraTokens.PaperFaint),
                    )
                    Text(state.colabStatus, color = if (state.colabConnected) AuraTokens.Safelight else AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    state.colabStorageError?.let { storageError ->
                        Text("ENCRYPTED CREDENTIAL STORAGE UNAVAILABLE", color = MaterialTheme.colorScheme.error, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        Text(storageError, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp)
                        TextButton(onClick = colabViewModel::retryColabSecureStorage) {
                            Text("RETRY SECURE STORAGE", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        }
                    }
                    state.colabError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { colabViewModel.connectColab(colabUrl, colabToken); colabToken = "" },
                            enabled = !state.colabChecking && state.colabStorageError == null && colabUrl.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void),
                        ) {
                            if (state.colabChecking) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            else Text(if (state.colabConfigured) "RECONNECT" else "CONNECT", fontFamily = JetBrainsMono, fontSize = 8.sp)
                        }
                        if (state.colabConfigured) TextButton(onClick = colabViewModel::disconnectColab) {
                            Text("DISCONNECT", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        }
                    }
                    Text("The bridge connection and cloud inpainting upload are available here. The selected image and reviewed mask are sent only when you start a cloud erase action. Disconnect or stop the Colab runtime to end access. The token is stored encrypted on this device.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 8.sp, lineHeight = 12.sp)
                }
                }
            },
        )

        AgentComposer(
            state = state,
            draft = draft,
            onDraftChange = { draft = it },
            onSubmit = ::submit,
            onStopResponse = onStopResponse,
            skillImportError = skillImportError,
            onClearSkillImportError = { skillImportError = null },
            onPickSkill = { skillPicker.launch(arrayOf("text/markdown", "text/plain", "text/*")) },
            onDownloadInpaintingModel = onDownloadInpaintingModel,
        )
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
private fun ModelStatusRow(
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
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AuraTokens.Safelight)
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(name, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Text("$size · ${if (ready) "LOCAL MODEL READY" else if (loading) "LOADING MODEL" else status.uppercase()}", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
            if (status == "Downloading") LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth(), color = AuraTokens.Safelight, trackColor = AuraTokens.Surface3)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 8.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        if (!ready && !loading && status != "Unsupported") androidx.compose.material3.TextButton(onClick = onAction) {
            Text(actionLabel, color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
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

private const val COLAB_NOTEBOOK_URL = "https://colab.research.google.com/github/samredwings/Aura-AI-Gallery/blob/main/tools/colab/aura_colab_bridge.ipynb"
