package ai.sakana.aura.gallery.presentation

import android.net.Uri
import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
    onClearHistory: () -> Unit,
    onDownloadTextModel: () -> Unit,
    onDownloadInpaintingModel: () -> Unit,
    onImportSkill: (String, String, String?) -> Unit,
    onRunActions: (List<PendingAgentAction>) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val context = LocalContext.current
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

    LaunchedEffect(state.messages.size, state.isThinking, state.isLoadingModel, state.modelError) {
        val extraRows = (if (state.isThinking || state.isLoadingModel) 1 else 0) + (if (!state.modelError.isNullOrBlank()) 1 else 0)
        val lastIndex = state.messages.size + extraRows - 1
        if (lastIndex >= 0) listState.animateScrollToItem(lastIndex)
    }
    LaunchedEffect(state.pendingActions) {
        if (state.pendingActions.isNotEmpty()) onRunActions(state.pendingActions)
    }

    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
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
                Text("The chat model and image-edit model are separate downloads. Qwen powers chat; LaMa powers local object removal.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(state.messages, key = { index, message -> "message-$index-${message.text.hashCode()}" }) { _, message ->
                AgentMessageBubble(message)
            }
            if (state.isThinking || state.isLoadingModel) {
                item(key = "typing-indicator") {
                    AgentTypingBubble(
                        label = when {
                            state.isRetrying -> "Retrying on this device…"
                            state.isLoadingModel -> "Loading the local chat model…"
                            else -> "Aura is thinking…"
                        },
                    )
     