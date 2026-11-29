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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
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
    val scrollState = rememberScrollState()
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

    LaunchedEffect(state.messages.size, state.isThinking) { scrollState.animateScrollTo(scrollState.maxValue) }
    LaunchedEffect(state.pendingActions) {
        if (state.pendingActions.isNotEmpty()) onRunActions(state.pendingActions)
    }

    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Aura Agent", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 30.sp)
                    Text("LOCAL MODEL · PRIVATE MEDIA · SAFE APP TOOLS", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 0.8.sp)
                }
                TextButton(
                    onClick = { confirmClearChat = true },
                    enabled = state.messages.size > 1 && !state.isThinking,
                ) { Text("CLEAR CHAT", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (hasMediaAccess) "$itemCount media items" else "Media access is off", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp)
                Text("${if (recognitionRunning) "ANALYSIS RUNNING" else "ANALYSIS IDLE"} · ${if (duplicateScanRunning) "SCAN RUNNING" else "SCAN IDLE"}", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
            }
            ModelStatusRow(
                name = AgentModelCatalog.LOCAL_LLM.displayName,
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
                Text("The text model downloads once to Aura's private storage. Prompts, images and edits stay on the device.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp)
            }
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            state.messages.forEach { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start) {
                    Column(
                        Modifier.fillMaxWidth(if (message.fromUser) 0.9f else 0.97f)
                            .background(if (message.fromUser) AuraTokens.Surface2 else AuraTokens.Surface1, RoundedCornerShape(12.dp))
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                    ) {
                        Text(if (message.fromUser) "YOU" else "AURA · ON DEVICE", color = if (message.fromUser) AuraTokens.Safelight else AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.7.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(message.text, color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                }
            }
            if (state.isThinking || state.isLoadingModel) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(8.dp)) {
                    CircularProgressIndicator(Modifier.height(16.dp), strokeWidth = 2.dp, color = AuraTokens.Safelight)
                    Text(
                        when {
                            state.isRetrying -> "Retrying on this device…"
                            state.isLoadingModel -> "Loading local model…"
                            else -> "Thinking on this device…"
                        },
                        color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp,
                    )
                }
            }
            state.modelError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 10.sp) }
            Spacer(Modifier.height(4.dp))
        }

        Column(Modifier.fillMaxWidth().background(AuraTokens.Surface1).padding(horizontal = 13.dp, vertical = 8.dp)) {
            Text("TRY A LOCAL ACTION", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(top = 4.dp)) {
                AgentQuickCommand("AI erase") { submit("Open my latest photo for AI erase and text removal") }
                AgentQuickCommand("Continue shots") { submit("Find continuation shots in my library") }
                AgentQuickCommand("Favorites") { submit("Open my favorites") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(top = 4.dp)) {
                AgentQuickCommand("Analyze library") { submit("Analyze my library and suggest People and AI Sets") }
                AgentQuickCommand("Scan duplicates") { submit("Scan my library for exact duplicates") }
                AgentQuickCommand("Settings") { submit("Open settings") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(1_000) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(if (state.isModelReady) "Ask Aura to edit or operate your gallery…" else "Download the model to chat…", fontSize = 10.sp) },
                    singleLine = true,
                    enabled = state.isModelReady && !state.isThinking,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = AuraTokens.Paper,
                        unfocusedTextColor = AuraTokens.Paper,
                        focusedBorderColor = AuraTokens.Safelight,
                        unfocusedBorderColor = AuraTokens.Hairline,
                        cursorColor = AuraTokens.Safelight,
                    ),
                )
                Button(
                    onClick = { submit(draft) },
                    enabled = state.isModelReady && !state.isThinking && draft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void, disabledContainerColor = AuraTokens.Surface3, disabledContentColor = AuraTokens.PaperFaint),
                ) { Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send to local model") }
            }
            skillImportError?.let { error ->
                Text(error, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${state.installedSkills} learned skill(s)", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                androidx.compose.material3.TextButton(onClick = { skillImportError = null; skillPicker.launch(arrayOf("text/markdown", "text/plain", "text/*")) }) {
                    Icon(Icons.Outlined.MenuBook, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.padding(end = 4.dp))
                    Text("LEARN SKILL", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("IMAGE MODEL · LAMA", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                TextButton(onClick = onDownloadInpaintingModel, enabled = state.inpaintDownload.status != "Downloading" && state.inpaintDownload.status != "Downloaded") {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.padding(end = 4.dp))
                    Text(if (state.inpaintDownload.status == "Downloaded") "READY" else "${state.inpaintDownload.status.uppercase()}", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                }
            }
            if (state.inpaintDownload.status == "Downloading") LinearProgressIndicator(progress = { state.inpaintDownload.progress / 100f }, modifier = Modifier.fillMaxWidth(), color = AuraTokens.Safelight, trackColor = AuraTokens.Surface3)
            state.inpaintDownload.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 9.sp) }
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
        if (!ready && !loading) androidx.compose.material3.TextButton(onClick = onAction) {
            Text(actionLabel, color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
        }
    }
}

@Composable
private fun AgentQuickCommand(label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label, fontFamily = Manrope, fontSize = 9.sp) })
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
