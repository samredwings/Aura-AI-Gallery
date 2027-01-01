package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.AuraInteractionTokens
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.recognition.AiSet
import ai.sakana.aura.gallery.domain.recognition.AiSetRules
import ai.sakana.aura.gallery.domain.recognition.SceneCluster

/**
 * AI Sets management and scene-suggestion review UI.
 *
 * Kept separate from GalleryRoute so scene grouping and user-confirmed set
 * management remain a focused presentation feature.
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiSetsScreen(
    items: List<MediaItem>,
    clusters: List<SceneCluster>,
    savedAiSets: List<AiSet>,
    onBack: () -> Unit,
    progress: RecognitionProgress,
    error: String?,
    onAnalyze: () -> Unit,
    onSaveAiSet: (String, List<String>) -> Unit,
    onRenameAiSet: (String, String) -> Unit,
    onMergeAiSets: (String, String) -> Unit,
    onRemoveMember: (String, String) -> Unit,
    onDeleteAiSet: (String) -> Unit,
    onDismissError: () -> Unit,
) {
    val mediaByUri = remember(items) { items.associateBy(MediaItem::contentUri) }
    val visibleUris = remember(items) { mediaByUri.keys }
    var pendingSaveUris by remember { mutableStateOf<List<String>?>(null) }
    val currentSaveUris = pendingSaveUris.orEmpty().filter(visibleUris::contains).distinct()
    var newSetName by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        PageHeader("AI Sets", "ON-DEVICE SCENE SIMILARITY", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfoRule(
                title = "Scene similarity suggestions",
                message = "Suggestions use broad visual features and are not guaranteed to describe the same room, outfit or composition. Save only the groups you confirm. Person identity is analyzed separately and is not used to create these scene suggestions.",
                modifier = Modifier,
            )
            if (error != null) ErrorRule(error, onDismissError)

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${savedAiSets.size} accessible AI Sets", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("${savedAiSets.sumOf { it.mediaUris.size }} visible memberships", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 10.sp)
                }
                AmberButton(
                    if (progress.isRunning) "ANALYZING" else if (progress.total > 0) "RESCAN" else "ANALYZE LIBRARY",
                    onAnalyze,
                    enabled = !progress.isRunning && items.isNotEmpty(),
                    height = 42,
                )
            }

            if (savedAiSets.isNotEmpty()) {
                Text("CONFIRMED SETS", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
                savedAiSets.forEach { set ->
                    SavedAiSetCard(
                        set = set,
                        mediaByUri = mediaByUri,
                        otherSets = savedAiSets.filterNot { it.id == set.id },
                        onRename = { name -> onRenameAiSet(set.id, name) },
                        onMerge = { targetSetId -> onMergeAiSets(targetSetId, set.id) },
                        onRemoveMember = { uri -> onRemoveMember(set.id, uri) },
                        onDelete = { onDeleteAiSet(set.id) },
                    )
                }
            }

            if (progress.isRunning || progress.total > 0) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AuraTokens.Surface1).padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text((progress.stage ?: if (progress.isRunning) "Preparing on-device models" else "Last analysis").uppercase(), color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        Text(if (progress.total > 0) "${progress.completed}/${progress.total}" else if (progress.isRunning) "QUEUED" else "—", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    if (progress.total > 0) {
                        LinearProgressIndicator(
                            progress = { progress.completed.toFloat() / progress.total },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = AuraTokens.Safelight,
                            trackColor = AuraTokens.Surface3,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = AuraTokens.Safelight,
                            trackColor = AuraTokens.Surface3,
                        )
                    }
                    if (!progress.isRunning) {
                        Spacer(Modifier.height(7.dp))
                        Text("${progress.processed} analyzed · ${progress.alreadyAnalyzed} reused · ${progress.skipped} skipped · ${progress.failed} failed", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
                    }
                    progress.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                }
            }

            Text("SUGGESTIONS TO REVIEW", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
            if (clusters.isEmpty()) {
                EmptyIndexState(
                    when {
                        progress.isRunning -> "Analyzing your gallery"
                        progress.total > 0 -> "No matching scene groups yet"
                        else -> "AI Sets are ready to analyze"
                    },
                    when {
                        items.isEmpty() -> "Add local photos or videos first. The scene indexer runs entirely on this device."
                        progress.isRunning -> "Your accessible photos and videos are being checked on this device. Matching groups will appear here when analysis finishes."
                        else -> "Run analysis to find visually related scenes across different dates. Suggestions are candidates for review, not proof that two files are identical."
                    },
                )
            } else {
                clusters.forEachIndexed { index, cluster ->
                    SceneClusterCard(
                        title = "Suggested Set ${(index + 1).toString().padStart(2, '0')}",
                        cluster = cluster,
                        mediaByUri = mediaByUri,
                        onSave = {
                            pendingSaveUris = cluster.mediaUris
                            newSetName = ""
                        },
                    )
                }
            }
            Text(
                "LOCAL ANALYSIS · NO MEDIA UPLOAD · ORIGINAL FILES UNCHANGED",
                color = AuraTokens.PaperFaint,
                fontFamily = JetBrainsMono,
                fontSize = 9.sp,
                letterSpacing = 0.4.sp,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }

    if (pendingSaveUris != null) {
        AlertDialog(
            onDismissRequest = { pendingSaveUris = null },
            title = { Text("Save confirmed AI Set") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Give this group a name. The selected media will be linked to a saved set; the original files will not be moved or changed.")
                    OutlinedTextField(
                        value = newSetName,
                        onValueChange = { newSetName = it.take(AiSetRules.MAX_NAME_LENGTH) },
                        label = { Text("AI Set name") },
                        placeholder = { Text("e.g. Bedroom setup") },
                        singleLine = true,
                    )
                    Text("${currentSaveUris.size} currently accessible media items", color = AuraTokens.PaperMuted, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newSetName.isNotBlank() && currentSaveUris.size >= 2,
                    onClick = {
                        onSaveAiSet(newSetName, currentSaveUris)
                        pendingSaveUris = null
                    },
                ) { Text("Save AI Set") }
            },
            dismissButton = { TextButton(onClick = { pendingSaveUris = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SavedAiSetCard(
    set: AiSet,
    mediaByUri: Map<String, MediaItem>,
    otherSets: List<AiSet>,
    onRename: (String) -> Unit,
    onMerge: (String) -> Unit,
    onRemoveMember: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember(set.id) { mutableStateOf(false) }
    var menuOpen by remember(set.id) { mutableStateOf(false) }
    var mergeMenuOpen by remember(set.id) { mutableStateOf(false) }
    var renameOpen by remember(set.id) { mutableStateOf(false) }
    var deleteOpen by remember(set.id) { mutableStateOf(false) }
    var renameValue by remember(set.id, set.name) { mutableStateOf(set.name) }

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AuraTokens.Surface1).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(set.name, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("${set.mediaUris.size} items · user confirmed", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
            }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreVert, "AI Set actions", tint = AuraTokens.PaperMuted) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(if (expanded) "Hide members" else "Manage members") }, onClick = { expanded = !expanded; menuOpen = false })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { renameValue = set.name; renameOpen = true; menuOpen = false })
                    if (otherSets.isNotEmpty()) {
                        DropdownMenuItem(text = { Text("Merge into another set") }, onClick = { mergeMenuOpen = true; menuOpen = false })
                    }
                    DropdownMenuItem(text = { Text("Delete AI Set") }, onClick = { deleteOpen = true; menuOpen = false })
                }
                DropdownMenu(expanded = mergeMenuOpen, onDismissRequest = { mergeMenuOpen = false }) {
                    otherSets.forEach { target ->
                        DropdownMenuItem(
                            text = { Text(target.name) },
                            onClick = { onMerge(target.id); mergeMenuOpen = false },
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            set.mediaUris.take(5).forEach { uri ->
                val media = mediaByUri[uri]
                if (media != null) {
                    Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(4.dp)).background(AuraTokens.Surface2)) {
                        if (media.isVideo) VideoFrameThumbnail(media, Modifier.fillMaxSize())
                        else AsyncImage(model = uri.toUri(), contentDescription = media.displayName, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            Text("REMOVE AN ITEM TO SPLIT IT OUT OF THIS SET", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.5.sp)
            set.mediaUris.forEach { uri ->
                val media = mediaByUri[uri]
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (media != null) {
                        AsyncImage(model = uri.toUri(), contentDescription = media.displayName, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
                    } else {
                        Box(Modifier.size(44.dp).background(AuraTokens.Surface2), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ImageNotSupported, null, tint = AuraTokens.PaperFaint) }
                    }
                    Text(media?.displayName ?: "Unavailable media item", Modifier.weight(1f).padding(horizontal = 9.dp), color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { onRemoveMember(uri) }, modifier = Modifier.size(AuraInteractionTokens.MinimumTouchTarget)) {
                        Icon(Icons.Outlined.Close, "Remove from AI Set", tint = AuraTokens.PaperMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }

    if (renameOpen) {
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            title = { Text("Rename AI Set") },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it.take(AiSetRules.MAX_NAME_LENGTH) },
                    singleLine = true,
                    label = { Text("Name") },
                )
            },
            confirmButton = { TextButton(enabled = renameValue.isNotBlank(), onClick = { onRename(renameValue); renameOpen = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renameOpen = false }) { Text("Cancel") } },
        )
    }
    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text("Delete this AI Set?") },
            text = { Text("Only the grouping and its name will be deleted. Your photos and videos will stay where they are.") },
            confirmButton = { TextButton(onClick = { onDelete(); deleteOpen = false }) { Text("Delete set") } },
            dismissButton = { TextButton(onClick = { deleteOpen = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SceneClusterCard(
    title: String,
    cluster: SceneCluster,
    mediaByUri: Map<String, MediaItem>,
    onSave: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AuraTokens.Surface1).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("${cluster.mediaUris.size} media items", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
            }
            Text("${(cluster.averageSimilarity * 100).toInt()}% avg", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 10.sp)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            cluster.mediaUris.take(4).forEach { uri ->
                val media = mediaByUri[uri]
                if (media != null) {
                    Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(4.dp)).background(AuraTokens.Surface2)) {
                        if (media.isVideo) VideoFrameThumbnail(media, Modifier.fillMaxSize())
                        else AsyncImage(model = uri.toUri(), contentDescription = media.displayName, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Unconfirmed scene suggestion", Modifier.weight(1f), color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp)
            TextButton(onClick = onSave, enabled = cluster.mediaUris.distinct().size >= 2) { Text("SAVE AS AI SET") }
        }
    }
}
