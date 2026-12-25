package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.AuraInteractionTokens
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.design.JetBrainsMono

@Composable
internal fun AgentComposer(
    state: LocalAgentUiState,
    draft: String,
    onDraftChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onStopResponse: () -> Unit,
    attachments: List<MediaItem> = emptyList(),
    onAddAttachment: () -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    canSubmitWithoutModel: (String) -> Boolean = { false },
) {
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(
        Modifier.fillMaxWidth().imePadding().background(AuraTokens.Surface1)
            .padding(horizontal = 13.dp, vertical = 9.dp),
    ) {
        if (AgentKeyboardLayoutPolicy.shouldShowSuggestedActions(state.messages.size, imeVisible)) {
            Text("SUGGESTED ACTIONS", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 5.dp, bottom = 7.dp),
            ) {
                AgentQuickCommand("AI erase") { onSubmit("Open my latest photo for AI erase and text removal") }
                AgentQuickCommand("Latest photo") { onSubmit("Show the most recent photo") }
                AgentQuickCommand("Continue shots") { onSubmit("Find continuation shots in my library") }
                AgentQuickCommand("Favorites") { onSubmit("Open my favorites") }
                AgentQuickCommand("Analyze library") { onSubmit("Analyze my library and suggest People and AI Sets") }
                AgentQuickCommand("Duplicates") { onSubmit("Scan my library for exact duplicates") }
                AgentQuickCommand("Settings") { onSubmit("Open settings") }
            }
        }
        if (attachments.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                attachments.forEach { media ->
                    AssistChip(
                        onClick = { onRemoveAttachment(media.contentUri) },
                        label = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                AgentAttachmentThumbnail(media, Modifier.size(38.dp))
                                Column {
                                    Text(
                                        if (media.isVideo) "VIDEO" else "PHOTO",
                                        maxLines = 1,
                                        fontSize = 7.sp,
                                        color = AuraTokens.PaperFaint,
                                    )
                                    Text(
                                        media.displayName ?: "Untitled",
                                        maxLines = 1,
                                        fontSize = 8.sp,
                                    )
                                }
                                Icon(Icons.Outlined.Close, contentDescription = "Remove ${media.displayName ?: "attachment"}", modifier = Modifier.size(13.dp))
                            }
                        },
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AuraTokens.Surface2).padding(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            IconButton(
                onClick = onAddAttachment,
                enabled = state.isModelReady && !state.isThinking,
                modifier = Modifier.size(AuraInteractionTokens.MinimumTouchTarget),
            ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = "Attach gallery media", tint = AuraTokens.Safelight)
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { onDraftChange(it.take(1_000)) },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        if (state.isModelReady) "Message Aura…" else "Type a supported offline action…",
                        fontSize = 11.sp,
                    )
                },
                singleLine = false,
                maxLines = 4,
                // Recognized local commands do not need the LLM; free-form chat still does.
                enabled = !state.isThinking,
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
                enabled = state.isGeneratingResponse || (
                    !state.isThinking && (
                        (state.isModelReady && (draft.isNotBlank() || attachments.isNotEmpty())) ||
                            (!state.isModelReady && canSubmitWithoutModel(draft))
                        )
                    ),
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
    }
}

@Composable
internal fun AgentAttachmentThumbnail(item: MediaItem, modifier: Modifier = Modifier) {
    if (item.isVideo) {
        VideoFrameThumbnail(item = item, modifier = modifier.clip(RoundedCornerShape(8.dp)))
    } else {
        val context = LocalContext.current
        val request = remember(item.contentUri) {
            ImageRequest.Builder(context)
                .data(item.contentUri.toUri())
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = item.displayName ?: "Attached photo",
            modifier = modifier.clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
private fun AgentQuickCommand(label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label, fontSize = 9.sp) })
}
