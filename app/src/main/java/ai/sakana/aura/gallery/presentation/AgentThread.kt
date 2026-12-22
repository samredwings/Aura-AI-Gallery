package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.data.local.AgentEditJobEntity
import ai.sakana.aura.gallery.domain.model.MediaItem
import java.text.DateFormat
import java.util.Date

@Composable
internal fun AgentThread(
    modifier: Modifier,
    listState: LazyListState,
    scrollConnection: NestedScrollConnection,
    messages: List<AgentChatEntry>,
    editJobs: List<AgentEditJobEntity>,
    onOpenEditResult: (AgentEditJobEntity) -> Unit,
    onShareEditResult: (AgentEditJobEntity) -> Unit,
    onRetryEditJob: (AgentEditJobEntity) -> Unit,
    streamingMessage: String?,
    isThinking: Boolean,
    isLoadingModel: Boolean,
    isRetrying: Boolean,
    errorMessage: String?,
    scrollState: AgentThreadScrollState,
    onJumpToLatest: () -> Unit,
    headerContent: @Composable () -> Unit,
) {
    Box(modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().nestedScroll(scrollConnection),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "agent-thread-header") { headerContent() }
            items(items = messages, key = { message -> message.id }) { message ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    AgentMessageBubble(message)
                    editJobs
                        .filter { it.requestMessageId == message.id }
                        .forEach { job ->
                            AgentEditJobCard(
                                job = job,
                                onOpen = { onOpenEditResult(job) },
                                onShare = { onShareEditResult(job) },
                                onRetry = { onRetryEditJob(job) },
                            )
                        }
                }
            }
            if (!streamingMessage.isNullOrBlank()) {
                item(key = "streaming") { AgentStreamingBubble(streamingMessage) }
            } else if (isThinking || isLoadingModel) {
                item(key = "typing") {
                    AgentTypingBubble(
                        label = when {
                            isRetrying -> "Retrying on this device…"
                            isLoadingModel -> "Loading the local chat model…"
                            else -> "Aura is thinking…"
                        },
                    )
                }
            }
            errorMessage?.takeIf { it.isNotBlank() }?.let { error ->
                item(key = "model-error") {
                    Text(error, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 10.sp, modifier = Modifier.padding(start = 38.dp))
                }
            }
        }
        if (scrollState.unseenCount > 0) {
            TextButton(
                onClick = onJumpToLatest,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            ) {
                Text(
                    "↓ JUMP TO LATEST · ${scrollState.unseenCount}",
                    color = AuraTokens.Void,
                    fontFamily = JetBrainsMono,
                    fontSize = 8.sp,
                    modifier = Modifier.background(AuraTokens.Safelight, RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun AgentMessageBubble(message: AgentChatEntry) {
    if (message.fromUser) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Column(
                Modifier.widthIn(max = 460.dp)
                    .background(AuraTokens.Surface2, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                Text("YOU", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.7.sp)
                if (message.attachmentUris.isNotEmpty()) {
                    Text(
                        "ATTACHED MEDIA · ${message.attachmentUris.size}",
                        color = AuraTokens.PaperFaint,
                        fontFamily = JetBrainsMono,
                        fontSize = 8.sp,
                        modifier = Modifier.padding(top = 5.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        message.attachmentUris.forEach { uri -> AgentMessageAttachment(uri) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(message.text, color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 13.sp, lineHeight = 19.sp)
                Text(agentMessageTimestamp(message.createdAtEpochMillis), color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 7.sp, modifier = Modifier.align(Alignment.End).padding(top = 5.dp))
            }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.Top) {
            Surface(shape = CircleShape, color = AuraTokens.Surface2, modifier = Modifier.size(30.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = "Aura", tint = AuraTokens.Safelight, modifier = Modifier.size(15.dp))
                }
            }
            Column(
                Modifier.weight(1f).padding(start = 8.dp)
                    .background(AuraTokens.Surface1, RoundedCornerShape(topStart = 5.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                Text("AURA · ON DEVICE", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.7.sp)
                Spacer(Modifier.height(4.dp))
                Text(message.text, color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 13.sp, lineHeight = 19.sp)
                Text(agentMessageTimestamp(message.createdAtEpochMillis), color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 7.sp, modifier = Modifier.align(Alignment.End).padding(top = 5.dp))
            }
        }
    }
}

@Composable
private fun AgentEditJobCard(
    job: AgentEditJobEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRetry: () -> Unit,
) {
    val sourceUri = remember(job.id, job.planJson) {
        runCatching {
            org.json.JSONObject(job.planJson ?: "{}")
                .optString("sourceContentUri")
                .takeIf { it.startsWith("content://") }
        }.getOrNull()
    }
    Surface(
        color = AuraTokens.Surface1,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 38.dp),
    ) {
        Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (job.stage == "COMMITTED") "EDIT RESULT" else "EDIT JOB",
                    color = AuraTokens.Safelight,
                    fontFamily = JetBrainsMono,
                    fontSize = 8.sp,
                    letterSpacing = 0.6.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(job.stage.replace('_', ' '), color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
            }
            when (job.stage) {
                "COMMITTED" -> {
                    if (sourceUri != null && job.committedVersionContentUri != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("BEFORE", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 7.sp)
                                AgentMessageAttachment(sourceUri)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("AFTER", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 7.sp)
                                AgentMessageAttachment(job.committedVersionContentUri)
                            }
                        }
                    } else {
                        job.committedVersionContentUri?.let { AgentMessageAttachment(it) }
                    }
                    Column {
                        Text("Saved as a new copy", color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 10.sp)
                        Text("The original file is unchanged.", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = onOpen) { Text("OPEN", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                        TextButton(onClick = onShare) { Text("SHARE", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                    }
                }
                "FAILED", "INTERRUPTED" -> {
                    Text(
                        job.errorMessage ?: "The edit did not finish. Your original media is unchanged.",
                        color = AuraTokens.PaperMuted,
                        fontFamily = Manrope,
                        fontSize = 9.sp,
                        lineHeight = 14.sp,
                    )
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = onRetry) { Text("TRY AGAIN", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                    }
                }
                "DISCARDED", "CANCELLED" -> {
                    Text("No new media was saved. The original remains unchanged.", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp)
                }
                else -> {
                    Text(
                        job.errorMessage ?: "Aura is preparing this edit in the selected editor.",
                        color = AuraTokens.PaperMuted,
                        fontFamily = Manrope,
                        fontSize = 9.sp,
                    )
                }
            }
        }
    }
}

private fun agentMessageTimestamp(epochMillis: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMillis))

@Composable
private fun AgentStreamingBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.Top) {
        Surface(shape = CircleShape, color = AuraTokens.Surface2, modifier = Modifier.size(30.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = "Aura is responding", tint = AuraTokens.Safelight, modifier = Modifier.size(15.dp))
            }
        }
        Column(
            Modifier.weight(1f).padding(start = 8.dp)
                .background(AuraTokens.Surface1, RoundedCornerShape(topStart = 5.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp),
        ) {
            Text("AURA · STREAMING", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.7.sp)
            Spacer(Modifier.height(4.dp))
            Text(text, color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun AgentTypingBubble(label: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = AuraTokens.Surface2, modifier = Modifier.size(30.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(15.dp))
            }
        }
        Row(
            Modifier.padding(start = 8.dp).background(AuraTokens.Surface1, RoundedCornerShape(18.dp)).padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = AuraTokens.Safelight)
            Text(label, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp)
        }
    }
}


@Composable
private fun AgentMessageAttachment(contentUri: String) {
    val isVideo = contentUri.contains("/video/")
    Box(
        Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)).background(AuraTokens.Surface3),
    ) {
        if (isVideo) {
            val item = androidx.compose.runtime.remember(contentUri) {
                MediaItem(
                    id = 0L,
                    contentUri = contentUri,
                    displayName = "Attached video",
                    mimeType = "video/mp4",
                    sizeBytes = 0L,
                    dateTakenEpochMillis = 0L,
                    width = 0,
                    height = 0,
                    isFavorite = false,
                    mediaType = "VIDEO",
                )
            }
            VideoFrameThumbnail(item, Modifier.fillMaxSize())
            Text(
                "VIDEO",
                color = AuraTokens.Paper,
                fontFamily = JetBrainsMono,
                fontSize = 7.sp,
                modifier = Modifier.align(Alignment.BottomStart)
                    .background(AuraTokens.Void.copy(alpha = 0.72f), RoundedCornerShape(topEnd = 5.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        } else {
            val context = LocalContext.current
            val request = androidx.compose.runtime.remember(contentUri) {
                ImageRequest.Builder(context).data(contentUri.toUri()).crossfade(false).build()
            }
            AsyncImage(
                model = request,
                contentDescription = "Attached photo",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}
