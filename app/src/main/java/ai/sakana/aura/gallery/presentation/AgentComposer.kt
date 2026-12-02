package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope

@Composable
internal fun AgentComposer(
    state: LocalAgentUiState,
    draft: String,
    onDraftChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onStopResponse: () -> Unit,
    skillImportError: String?,
    onClearSkillImportError: () -> Unit,
    onPickSkill: () -> Unit,
    onDownloadInpaintingModel: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().imePadding().background(AuraTokens.Surface1)
            .padding(horizontal = 13.dp, vertical = 9.dp),
    ) {
        if (state.messages.size <= 1) {
            Text("SUGGESTED ACTIONS", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(top = 5.dp, bottom = 7.dp)) {
                AgentQuickCommand("AI erase") { onSubmit("Open my latest photo for AI erase and text removal") }
                AgentQuickCommand("Continue shots") { onSubmit("Find continuation shots in my library") }
                AgentQuickCommand("Favorites") { onSubmit("Open my favorites") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(bottom = 7.dp)) {
                AgentQuickCommand("Analyze library") { onSubmit("Analyze my library and suggest People and AI Sets") }
                AgentQuickCommand("Duplicates") { onSubmit("Scan my library for exact duplicates") }
                AgentQuickCommand("Settings") { onSubmit("Open settings") }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AuraTokens.Surface2).padding(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { onDraftChange(it.take(1_000)) },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (state.isModelReady) "Message Aura…" else "Download Qwen3 to start chatting…", fontSize = 11.sp) },
                singleLine = false,
                maxLines = 4,
                enabled = state.isModelReady && !state.isThinking,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = AuraTokens.Paper,
                    unfocusedTextColor = AuraTokens.Paper,
                    focusedBorderColor = AuraTokens.Safelight,
                    unfocusedBorderColor = AuraTokens.Hairline,
                    cursorColor = AuraTokens.Safelight,
                    focusedContainerColor = AuraTokens.Surface1,
                    unfocusedContainerColor = AuraTokens.Surface1,
                ),
            )
            Button(
                onClick = { if (state.isGeneratingResponse) onStopResponse() else onSubmit(draft) },
                enabled = state.isGeneratingResponse || (state.isModelReady && !state.isThinking && draft.isNotBlank()),
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void, disabledContainerColor = AuraTokens.Surface3, disabledContentColor = AuraTokens.PaperFaint),
            ) {
                if (state.isGeneratingResponse) {
                    Text("■", fontSize = 15.sp, color = AuraTokens.Void)
                } else {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send message")
                }
            }
        }
        skillImportError?.let { error ->
            Text(error, color = androidx.compose.material3.MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${state.installedSkills} learned skill(s)", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
            TextButton(onClick = { onClearSkillImportError(); onPickSkill() }) {
                Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.padding(end = 4.dp))
                Text("LEARN SKILL", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("IMAGE EDIT MODEL · LaMa", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                Text("Separate from the Qwen chat model", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 8.sp)
            }
            TextButton(
                onClick = onDownloadInpaintingModel,
                enabled = state.inpaintDownload.status !in setOf("Downloading", "Downloaded", "Ready", "Unsupported"),
            ) {
                Icon(Icons.Outlined.CloudDownload, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.padding(end = 4.dp))
                Text(
                    when (state.inpaintDownload.status) {
                        "Downloaded", "Ready" -> "READY"
                        "Downloading" -> "${state.inpaintDownload.progress}%"
                        "Not downloaded" -> "DOWNLOAD"
                        else -> state.inpaintDownload.status.uppercase()
                    },
                    color = AuraTokens.Safelight,
                    fontFamily = JetBrainsMono,
                    fontSize = 8.sp,
                )
            }
        }
        if (state.inpaintDownload.status == "Downloading") {
            LinearProgressIndicator(
                progress = { state.inpaintDownload.progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = AuraTokens.Safelight,
                trackColor = AuraTokens.Surface3,
            )
        }
        state.inpaintDownload.error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error, fontSize = 9.sp) }
    }
}

@Composable
private fun AgentQuickCommand(label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label, fontSize = 9.sp) })
}
