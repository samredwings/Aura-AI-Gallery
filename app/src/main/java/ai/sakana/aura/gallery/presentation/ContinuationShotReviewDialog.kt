package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesomeMotion
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.AuraInteractionTokens
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.agent.ShotSequence
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.recognition.AiSetRules
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ContinuationShotReviewDialog(
    suggestions: List<ShotSequence>,
    items: List<MediaItem>,
    isFinding: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: suspend (String, List<String>) -> Unit,
) {
    val mediaByUri = remember(items) { items.associateBy(MediaItem::contentUri) }
    var selectedForSave by remember { mutableStateOf<ShotSequence?>(null) }
    var setName by remember(selectedForSave) { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val dateFormat = remember {
        DateTimeFormatter.ofPattern("d MMM · HH:mm", Locale.getDefault()).withZone(ZoneId.systemDefault())
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp).heightIn(max = 760.dp),
            color = AuraTokens.Void,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, AuraTokens.HairlineStrong),
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(AuraInteractionTokens.MinimumTouchTarget)) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close suggestions", tint = AuraTokens.PaperMuted)
                    }
                    Column(Modifier.weight(1f).padding(start = 7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("SHOT SEQUENCES", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 1.sp)
                        Text("Continue the moment", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 27.sp)
                    }
                    Surface(shape = CircleShape, color = AuraTokens.Surface2) {
                        Icon(Icons.Outlined.AutoAwesomeMotion, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.padding(9.dp).size(19.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Candidates are matched from capture time, frame shape and perceptual similarity. They are suggestions, not confirmed sequences.",
                    color = AuraTokens.PaperMuted,
                    fontFamily = Manrope,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                )
                Spacer(Modifier.height(12.dp))
                when {
                    isFinding -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        Text("LOOKING FOR RELATED SHOTS…", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp)
                    }
                    error != null -> Text(error, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 11.sp)
                    suggestions.isEmpty() -> Column(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.ImageSearch, contentDescription = null, tint = AuraTokens.PaperFaint, modifier = Modifier.size(30.dp))
                        Text("No continuation candidates yet", color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Add or index more photos. The sequence finder needs at least two shots with compatible timing and perceptual hashes.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp)
                    }
                    else -> Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("${suggestions.size} SUGGESTED GROUP${if (suggestions.size == 1) "" else "S"}", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
                        suggestions.forEachIndexed { index, sequence ->
                            val groupItems = sequence.contentUris.mapNotNull(mediaByUri::get)
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AuraTokens.Surface1)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("SEQUENCE ${(index + 1).toString().padStart(2, '0')}", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                                        Text(
                                            "${groupItems.size} photos · ${dateFormat.format(Instant.ofEpochMilli(sequence.startEpochMillis))}",
                                            color = AuraTokens.Paper,
                                            fontFamily = Manrope,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    Surface(shape = CircleShape, color = AuraTokens.Surface3) {
                                        Text("${groupItems.size}", Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp)
                                    }
                                }
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    groupItems.take(8).forEach { item ->
                                        AsyncImage(
                                            model = item.contentUri.toUri(),
                                            contentDescription = item.displayName ?: "Suggested continuation photo",
                                            modifier = Modifier.size(68.dp).clip(RoundedCornerShape(9.dp)),
                                            contentScale = ContentScale.Crop,
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${dateFormat.format(Instant.ofEpochMilli(sequence.startEpochMillis))} – ${dateFormat.format(Instant.ofEpochMilli(sequence.endEpochMillis))}",
                                        color = AuraTokens.PaperFaint,
                                        fontFamily = JetBrainsMono,
                                        fontSize = 7.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    TextButton(
                                        onClick = {
                                            selectedForSave = sequence
                                            setName = "Continuation ${index + 1}"
                                            saveError = null
                                        },
                                        enabled = groupItems.size >= AiSetRules.MIN_SET_SIZE,
                                    ) {
                                        Text("SAVE AS AI SET", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(13.dp))
                    Text("Nothing is saved until you confirm a name below.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp)
                }
            }
        }
    }

    selectedForSave?.let { sequence ->
        AlertDialog(
            onDismissRequest = { if (!isSaving) selectedForSave = null },
            title = { Text("Save continuation set") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("Save ${sequence.contentUris.distinct().size} photos as a user-confirmed AI Set. Original files stay unchanged.", fontSize = 12.sp)
                    OutlinedTextField(
                        value = setName,
                        onValueChange = { setName = it.take(AiSetRules.MAX_NAME_LENGTH) },
                        label = { Text("Set name") },
                        singleLine = true,
                        enabled = !isSaving,
                    )
                    saveError?.let { Text(it, color = AuraTokens.PaperMuted, fontSize = 11.sp) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isSaving) return@Button
                        coroutineScope.launch {
                            isSaving = true
                            saveError = null
                            try {
                                onSave(setName.trim(), sequence.contentUris.distinct())
                                selectedForSave = null
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                saveError = error.message ?: "The AI Set could not be saved. Your selection is still available."
                            } finally {
                                isSaving = false
                            }
                        }
                    },
                    enabled = !isSaving && setName.isNotBlank() && sequence.contentUris.distinct().size >= AiSetRules.MIN_SET_SIZE,
                    colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void),
                ) { Text(if (isSaving) "SAVING…" else "SAVE SET") }
            },
            dismissButton = { TextButton(onClick = { if (!isSaving) selectedForSave = null }, enabled = !isSaving) { Text("CANCEL") } },
        )
    }
}
