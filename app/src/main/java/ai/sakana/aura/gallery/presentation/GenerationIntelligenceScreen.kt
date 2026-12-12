package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.sakana.aura.gallery.data.local.GenerationCharacterEntity
import ai.sakana.aura.gallery.data.local.GenerationCharacterMemberEntity
import ai.sakana.aura.gallery.data.local.GenerationCharacterReferenceEntity
import ai.sakana.aura.gallery.data.local.GenerationProvenanceEntity
import ai.sakana.aura.gallery.data.local.MediaRelationshipEntity
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem

private enum class GenerationTab(val label: String) { COLLECTIONS("Collections"), CHARACTERS("Characters"), LINEAGE("Lineage") }

@Composable
fun GenerationIntelligenceScreen(
    viewModel: GenerationIntelligenceViewModel,
    items: List<MediaItem>,
    onBack: () -> Unit,
    onOpenPeople: () -> Unit,
    onOpenAiSets: () -> Unit,
    isLibraryComplete: Boolean = true,
) {
    val characters by viewModel.characters.collectAsState()
    val members by viewModel.characterMembers.collectAsState()
    val references by viewModel.characterReferences.collectAsState()
    val relationships by viewModel.relationships.collectAsState()
    val provenance by viewModel.provenance.collectAsState()
    val videoKeyframeCount by viewModel.videoKeyframeCount.collectAsState()
    val videoIndexState by viewModel.videoKeyframeIndexState.collectAsState()
    val status by viewModel.status.collectAsState()
    val visibleItemIds = remember(items) { items.mapTo(mutableSetOf()) { it.id } }
    val visibleMembers = remember(members, visibleItemIds) { members.filter { it.mediaItemId in visibleItemIds } }
    val visibleCharacterIds = remember(visibleMembers) {
        visibleMembers.mapTo(mutableSetOf()) { it.characterId }
    }
    val visibleCharacters = remember(characters, visibleCharacterIds) { characters.filter { it.id in visibleCharacterIds } }
    val visibleReferences = remember(references, visibleCharacterIds, visibleItemIds) {
        references.filter { it.characterId in visibleCharacterIds && it.mediaItemId in visibleItemIds }
    }
    val visibleRelationships = remember(relationships, visibleItemIds) {
        relationships.filter { it.fromMediaItemId in visibleItemIds && it.toMediaItemId in visibleItemIds }
    }
    val visibleProvenance = remember(provenance, visibleItemIds) {
        provenance.filter { it.mediaItemId in visibleItemIds && (it.parentMediaItemId == null || it.parentMediaItemId in visibleItemIds) }
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var relationshipFilter by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = AuraTokens.Paper)
            }
            Column(Modifier.weight(1f)) {
                Text("Generation Intelligence", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Text("LOCAL · USER-CONTROLLED · NON-DESTRUCTIVE", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 9.sp)
            }
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(22.dp))
        }
        PrimaryScrollableTabRow(
            selectedTabIndex = tab,
            containerColor = AuraTokens.Void,
            contentColor = AuraTokens.Safelight,
        ) {
            GenerationTab.entries.forEachIndexed { index, destination ->
                Tab(
                    selected = tab == index,
                    onClick = { tab = index },
                    text = { Text(destination.label, fontFamily = Manrope, fontSize = 12.sp) },
                )
            }
        }
        if (status != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(10.dp)).background(AuraTokens.Surface2).clickable { viewModel.clearStatus() }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(status.orEmpty(), color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text("DISMISS", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
            }
        }
        when (GenerationTab.entries[tab]) {
            GenerationTab.COLLECTIONS -> CollectionsPanel(
                viewModel = viewModel,
                items = items,
                characters = visibleCharacters,
                members = visibleMembers,
                referenceCount = visibleReferences.size,
                relationships = visibleRelationships,
                provenance = visibleProvenance,
                videoKeyframeCount = if (isLibraryComplete) videoKeyframeCount else 0,
                videoIndexState = videoIndexState,
                isLibraryComplete = isLibraryComplete,
                onOpenPeople = onOpenPeople,
                onOpenAiSets = onOpenAiSets,
                onOpenCharacters = { tab = 1 },
                onOpenLineage = { filter -> relationshipFilter = filter; tab = 2 },
            )
            GenerationTab.CHARACTERS -> CharactersPanel(viewModel, items, visibleCharacters, visibleMembers, visibleReferences)
            GenerationTab.LINEAGE -> LineagePanel(viewModel, items, visibleRelationships, visibleProvenance, relationshipFilter)
        }
    }
}

@Composable
private fun CollectionsPanel(
    viewModel: GenerationIntelligenceViewModel,
    items: List<MediaItem>,
    characters: List<GenerationCharacterEntity>,
    members: List<GenerationCharacterMemberEntity>,
    referenceCount: Int,
    relationships: List<MediaRelationshipEntity>,
    provenance: List<GenerationProvenanceEntity>,
    videoKeyframeCount: Int,
    videoIndexState: VideoKeyframeIndexState,
    isLibraryComplete: Boolean,
    onOpenPeople: () -> Unit,
    onOpenAiSets: () -> Unit,
    onOpenCharacters: () -> Unit,
    onOpenLineage: (String?) -> Unit,
) {
    val content = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
    Column(content, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("SMART COLLECTIONS", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
        Text(
            "Collections are references to your library, not duplicate files. Similarity never proves identity, and character groups stay separate from personal People groups.",
            color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 12.sp,
        )
        val availableVideos = items.count(MediaItem::isVideo)
        if (availableVideos > 0 && isLibraryComplete) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface2),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.VideoLibrary, contentDescription = null, tint = AuraTokens.AuraA)
                        Spacer(Modifier.width(8.dp))
                        Text("VIDEO KEYFRAME INDEX", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 9.sp)
                        Spacer(Modifier.weight(1f))
                        Text("$videoKeyframeCount FRAMES", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                    Text(
                        "Index up to six representative 224px frames per video, locally. Frames stay attached to the parent video; no duplicate gallery items or face-identity inference are created.",
                        color = AuraTokens.PaperFaint,
                        fontFamily = Manrope,
                        fontSize = 11.sp,
                    )
                    if (videoIndexState.isRunning) {
                        Text(
                            "INDEXING ${videoIndexState.processedVideos}/${videoIndexState.totalVideos} · ${videoIndexState.indexedKeyframes} KEYFRAMES",
                            color = AuraTokens.AuraA,
                            fontFamily = JetBrainsMono,
                            fontSize = 8.sp,
                        )
                        videoIndexState.currentVideoLabel?.let { label ->
                            Text(
                                "$label · ${videoIndexState.stage.orEmpty()}",
                                color = AuraTokens.PaperMuted,
                                fontFamily = Manrope,
                                fontSize = 10.sp,
                                maxLines = 2,
                            )
                        }
                        TextButton(
                            onClick = viewModel::cancelVideoKeyframeIndex,
                            modifier = Modifier.align(Alignment.End),
                        ) { Text("CANCEL INDEX", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                    } else {
                        Text(
                            "$availableVideos videos available · up to 100 per run",
                            color = AuraTokens.PaperMuted,
                            fontFamily = Manrope,
                            fontSize = 10.sp,
                        )
                    }
                    Button(
                        onClick = { viewModel.indexVideoKeyframes(items) },
                        enabled = !videoIndexState.isRunning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AuraTokens.AuraA,
                            contentColor = AuraTokens.InkOnAccent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (videoIndexState.isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = AuraTokens.InkOnAccent,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("INDEXING VIDEOS", fontFamily = Manrope, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Outlined.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("INDEX VIDEO KEYFRAMES", fontFamily = Manrope, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        SmartCollectionCard("People", "Personal-photo face groups", Icons.Outlined.PeopleOutline, null, onOpenPeople)
        SmartCollectionCard(
            "Characters",
            "User-managed fictional subjects and reference images",
            Icons.Outlined.AutoAwesome,
            "${characters.size} characters · ${members.size} members · $referenceCount refs",
            onOpenCharacters,
        )
        SmartCollectionCard(
            "Generation Sets", "Known parent and generation-job relationships", Icons.Outlined.CollectionsBookmark,
            "${relationships.count { it.reviewState == "CONFIRMED" && it.relationshipType in setOf("DERIVED_FROM", "SAME_GENERATION_JOB") }} confirmed links",
        ) { onOpenLineage("GENERATION_SETS") }
        SmartCollectionCard(
            "Similar Shots", "Manually confirmed visual/composition relationships", Icons.Outlined.ImageSearch,
            "${relationships.count { it.reviewState == "CONFIRMED" && it.relationshipType == "VISUALLY_SIMILAR" }} confirmed links",
        ) { onOpenLineage("VISUALLY_SIMILAR") }
        SmartCollectionCard(
            "Moments", "Scene relationships kept separate from character identity", Icons.Outlined.PhotoLibrary,
            "${relationships.count { it.reviewState == "CONFIRMED" && it.relationshipType == "SAME_SCENE" }} confirmed links",
        ) { onOpenLineage("SAME_SCENE") }
        SmartCollectionCard(
            "Video Sequences", "Locally indexed scene keyframes plus user-linked clip continuity", Icons.Outlined.VideoLibrary,
            "$videoKeyframeCount frames · ${relationships.count { it.reviewState == "CONFIRMED" && it.relationshipType == "CONTINUATION_OF" }} confirmed links",
        ) { onOpenLineage("CONTINUATION_OF") }
        SmartCollectionCard("AI Sets", "Existing on-device scene collections", Icons.Outlined.FolderSpecial, null, onOpenAiSets)
        val imported = provenance.count { it.originKind == "EMBEDDED_METADATA" }
        Text("$imported assets have locally imported generator metadata. Imported metadata is unverified until you confirm it.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
    }
}

@Composable
private fun SmartCollectionCard(title: String, subtitle: String, icon: ImageVector, count: String?, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(subtitle, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
                if (count != null) Text(count, color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun CharactersPanel(
    viewModel: GenerationIntelligenceViewModel,
    items: List<MediaItem>,
    characters: List<GenerationCharacterEntity>,
    members: List<GenerationCharacterMemberEntity>,
    references: List<GenerationCharacterReferenceEntity>,
) {
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<GenerationCharacterEntity?>(null) }
    var addingTo by remember { mutableStateOf<GenerationCharacterEntity?>(null) }
    var memberSearch by remember { mutableStateOf("") }
    var selectedMemberIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val mediaById = remember(items) { items.associateBy(MediaItem::id) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("YOUR FICTIONAL CHARACTERS", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "Choose reference images from a character's confirmed members. A primary reference is a manual anchor for future descriptors; selection does not run identity matching or alter the original file.",
                    color = AuraTokens.PaperFaint,
                    fontFamily = Manrope,
                    fontSize = 10.sp,
                )
            }
            Button(onClick = { showCreate = true }) { Icon(Icons.Outlined.Add, null); Text("Create") }
        }
        if (characters.isEmpty()) {
            EmptyRule("No character groups yet", "Create a fictional-character profile, then add reference images or variations from your library.")
        }
        characters.forEach { character ->
            val characterMembers = members.filter { it.characterId == character.id }
            val characterReferences = references.filter { it.characterId == character.id }
            val primaryReferenceCount = characterReferences.count { it.referenceRole == ai.sakana.aura.gallery.domain.generation.CharacterReferenceRole.PRIMARY }
            Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(character.name, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(
                                "${characterMembers.size} media · ${characterReferences.size} references · $primaryReferenceCount primary",
                                color = AuraTokens.Safelight,
                                fontFamily = JetBrainsMono,
                                fontSize = 8.sp,
                            )
                        }
                        IconButton(onClick = { editing = character }) { Icon(Icons.Outlined.Edit, "Rename", tint = AuraTokens.Paper) }
                        IconButton(onClick = { viewModel.deleteCharacter(character.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete character group", tint = AuraTokens.PaperFaint) }
                    }
                    characterMembers.forEach { member ->
                        val media = mediaById[member.mediaItemId]
                        val reference = characterReferences.firstOrNull { it.mediaItemId == member.mediaItemId }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    media?.displayName ?: "Unavailable media #${member.mediaItemId}",
                                    color = AuraTokens.PaperFaint,
                                    fontFamily = Manrope,
                                    fontSize = 10.sp,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (reference?.referenceRole == ai.sakana.aura.gallery.domain.generation.CharacterReferenceRole.PRIMARY) {
                                    Text("PRIMARY", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 7.sp)
                                } else if (reference != null) {
                                    Text("REFERENCE", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 7.sp)
                                }
                                IconButton(onClick = { viewModel.removeCharacterMember(character.id, member.mediaItemId) }) {
                                    Icon(Icons.Outlined.RemoveCircleOutline, "Remove membership", tint = AuraTokens.PaperFaint, modifier = Modifier.size(18.dp))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (reference != null) {
                                    TextButton(
                                        onClick = { viewModel.removeCharacterReference(character.id, member.mediaItemId) },
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                                    ) {
                                        Text("REMOVE REFERENCE", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 7.sp)
                                    }
                                    if (reference.referenceRole != ai.sakana.aura.gallery.domain.generation.CharacterReferenceRole.PRIMARY) {
                                        TextButton(
                                            onClick = { viewModel.setCharacterReferencePrimary(character.id, member.mediaItemId) },
                                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                                        ) {
                                            Text("MAKE PRIMARY", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 7.sp)
                                        }
                                    }
                                } else if (media != null && !media.isVideo && media.mimeType?.startsWith("image/") == true) {
                                    TextButton(
                                        onClick = { viewModel.addCharacterReference(character.id, member.mediaItemId) },
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                                    ) {
                                        Text("ADD REFERENCE", color = AuraTokens.AuraA, fontFamily = JetBrainsMono, fontSize = 7.sp)
                                    }
                                } else {
                                    Text("STILL IMAGES ONLY", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 7.sp)
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            memberSearch = ""
                            selectedMemberIds = emptySet()
                            addingTo = character
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Add, null); Text("Add from library")
                    }
                }
            }
        }
    }
    if (showCreate) {
        NameDialog("Create character", "Character name", onDismiss = { showCreate = false }) { name ->
            viewModel.createCharacter(name)
            showCreate = false
        }
    }
    editing?.let { character ->
        NameDialog("Rename character", character.name, onDismiss = { editing = null }) { name ->
            viewModel.renameCharacter(character.id, name)
            editing = null
        }
    }
    addingTo?.let { character ->
        val alreadyAdded = remember(members, character.id) {
            members.filter { it.characterId == character.id }.map { it.mediaItemId }.toSet()
        }
        val availableMedia = remember(items, alreadyAdded) { items.filterNot { it.id in alreadyAdded } }
        val filteredMedia = remember(availableMedia, memberSearch) {
            val query = memberSearch.trim()
            if (query.isBlank()) availableMedia
            else availableMedia.filter { media ->
                media.displayName.orEmpty().contains(query, ignoreCase = true) ||
                    media.bucketName.contains(query, ignoreCase = true) ||
                    media.relativePath.contains(query, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = {
                addingTo = null
                selectedMemberIds = emptySet()
            },
            title = { Text("Add media to ${character.name}") },
            text = {
                Column(Modifier.fillMaxWidth().height(400.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = memberSearch,
                        onValueChange = { memberSearch = it.take(100) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Search photos and videos") },
                    )
                    Text("${filteredMedia.size} available · ${selectedMemberIds.size} selected", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    if (filteredMedia.isEmpty()) {
                        EmptyRule("No matching media", "Try another filename, album or folder name.")
                    } else {
                        LazyColumn(Modifier.weight(1f)) {
                            items(count = filteredMedia.size, key = { filteredMedia[it].id }) { index ->
                                val media = filteredMedia[index]
                                val checked = media.id in selectedMemberIds
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        selectedMemberIds = if (checked) selectedMemberIds - media.id else selectedMemberIds + media.id
                                    }.padding(vertical = 3.dp, horizontal = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { selected ->
                                            selectedMemberIds = if (selected) selectedMemberIds + media.id else selectedMemberIds - media.id
                                        },
                                    )
                                    Icon(
                                        if (media.isVideo) Icons.Outlined.Movie else Icons.Outlined.PhotoLibrary,
                                        contentDescription = null,
                                        tint = AuraTokens.Safelight,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                        Text(
                                            media.displayName ?: "${if (media.isVideo) "Video" else "Image"} #${media.id}",
                                            color = AuraTokens.Paper,
                                            fontFamily = Manrope,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(media.bucketName, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 8.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selectedMemberIds.isNotEmpty(),
                    onClick = {
                        selectedMemberIds.forEach { mediaId -> viewModel.addCharacterMember(character.id, mediaId) }
                        addingTo = null
                        selectedMemberIds = emptySet()
                    },
                ) { Text("ADD ${selectedMemberIds.size} ITEMS") }
            },
            dismissButton = {
                TextButton(onClick = {
                    addingTo = null
                    selectedMemberIds = emptySet()
                }) { Text("CANCEL") }
            },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it.take(100) }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank() && name.trim().length <= 80) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LineagePanel(
    viewModel: GenerationIntelligenceViewModel,
    items: List<MediaItem>,
    relationships: List<MediaRelationshipEntity>,
    provenance: List<GenerationProvenanceEntity>,
    initialRelationshipFilter: String?,
) {
    var metadataItemId by rememberSaveable { mutableStateOf<Long?>(null) }
    var fromId by rememberSaveable { mutableStateOf<Long?>(null) }
    var toId by rememberSaveable { mutableStateOf<Long?>(null) }
    var relationType by rememberSaveable { mutableStateOf("DERIVED_FROM") }
    val pngItems = remember(items) { items.filter { !it.isVideo && it.mimeType == "image/png" } }
    val mediaById = remember(items) { items.associateBy(MediaItem::id) }
    val provenanceByMedia = remember(provenance) { provenance.associateBy(GenerationProvenanceEntity::mediaItemId) }
    var relationshipFilter by remember(initialRelationshipFilter) { mutableStateOf(initialRelationshipFilter) }
    val filteredRelationships = relationships.filter { relation ->
        when (relationshipFilter) {
            null -> true
            "GENERATION_SETS" -> relation.relationshipType in setOf("DERIVED_FROM", "SAME_GENERATION_JOB")
            else -> relation.relationshipType == relationshipFilter
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InfoCard(
            "Embedded metadata import",
            "Reads bounded PNG tEXt/iTXt chunks for ComfyUI and Automatic1111. The prompt itself is not saved; only an optional SHA-256 fingerprint is stored. Metadata stays UNVERIFIED until you review it.",
        )
        MediaPicker("PNG image", pngItems, metadataItemId) { metadataItemId = it }
        Button(
            onClick = { pngItems.firstOrNull { it.id == metadataItemId }?.let(viewModel::importPngMetadata) },
            enabled = metadataItemId != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Icon(Icons.Outlined.Refresh, null); Text("Read embedded metadata") }
        if (pngItems.isEmpty()) Text("No PNG images are currently available in the visible library.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)

        Text("EXPLICIT LINEAGE & RELATIONSHIPS", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
        InfoCard(
            "Create a link you know is true",
            "Choose the source/earlier asset first and the derived/later asset second. Links created here are user-confirmed, not AI guesses.",
        )
        MediaPicker("Source / earlier item", items, fromId) { fromId = it }
        MediaPicker("Derived / later item", items, toId) { toId = it }
        RelationshipPicker(relationType) { relationType = it }
        Button(
            onClick = {
                val source = items.firstOrNull { it.id == fromId }
                val target = items.firstOrNull { it.id == toId }
                if (source != null && target != null) viewModel.createRelationship(source, target, relationType)
            },
            enabled = fromId != null && toId != null && fromId != toId,
            modifier = Modifier.fillMaxWidth(),
        ) { Icon(Icons.Outlined.Link, null); Text("Save confirmed relationship") }

        Text("SAVED RELATIONSHIPS", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
        RelationshipPicker(relationshipFilter ?: "ALL", allowAll = true) { relationshipFilter = it.takeUnless { value -> value == "ALL" } }
        if (filteredRelationships.isEmpty()) EmptyRule("No relationships recorded", "Import supported PNG metadata or add a lineage link above. Aura does not invent matches.")
        filteredRelationships.take(100).forEach { relation ->
            val from = mediaById[relation.fromMediaItemId]?.displayName ?: "Media #${relation.fromMediaItemId}"
            val to = mediaById[relation.toMediaItemId]?.displayName ?: "Media #${relation.toMediaItemId}"
            Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1), shape = RoundedCornerShape(10.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(relation.relationshipType.replace('_', ' '), color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Text("$from  →  $to", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${relation.evidenceSource} · ${relation.reviewState}", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    if (relation.reviewState == "SUGGESTED") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { viewModel.reviewRelationship(relation.id, true) }) { Text("Confirm") }
                            TextButton(onClick = { viewModel.reviewRelationship(relation.id, false) }) { Text("Reject") }
                        }
                    }
                }
            }
        }

        Text("IMPORTED PROVENANCE", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
        if (provenance.isEmpty()) Text("No generation provenance yet.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
        provenance.take(100).forEach { record ->
            val name = mediaById[record.mediaItemId]?.displayName ?: "Media #${record.mediaItemId}"
            Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1), shape = RoundedCornerShape(10.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(name, color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${record.providerId ?: record.originKind} · ${record.modelId ?: "model unknown"} · ${record.metadataTrust}", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    record.seed?.let { Text("Seed: $it", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                    record.parentMediaItemId?.let { parent ->
                        Text("Derived from: ${mediaById[parent]?.displayName ?: "Media #$parent"}", color = AuraTokens.Safelight, fontFamily = Manrope, fontSize = 9.sp)
                    }
                    record.promptHash?.let { Text("Prompt fingerprint: ${it.take(16)}…", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp) }
                    if (record.metadataTrust == "UNVERIFIED" && record.providerId in setOf("comfyui", "automatic1111")) {
                        TextButton(onClick = { viewModel.confirmEmbeddedMetadata(record.mediaItemId) }) { Text("Trust these imported fields") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaPicker(label: String, items: List<MediaItem>, selectedId: Long?, onSelect: (Long) -> Unit) {
    var pickerOpen by remember { mutableStateOf(false) }
    var search by remember(label) { mutableStateOf("") }
    val selected = items.firstOrNull { it.id == selectedId }
    val filteredItems = remember(items, search) {
        val query = search.trim()
        if (query.isBlank()) items
        else items.filter { media ->
            media.displayName.orEmpty().contains(query, ignoreCase = true) ||
                media.bucketName.contains(query, ignoreCase = true) ||
                media.relativePath.contains(query, ignoreCase = true)
        }
    }
    OutlinedButton(onClick = { search = ""; pickerOpen = true }, modifier = Modifier.fillMaxWidth()) {
        Text("$label: ${selected?.displayName ?: "Choose media"}", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (pickerOpen) {
        AlertDialog(
            onDismissRequest = { pickerOpen = false },
            title = { Text("Choose $label") },
            text = {
                Column(Modifier.fillMaxWidth().height(390.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it.take(100) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Search filename, album or folder") },
                    )
                    Text("${filteredItems.size} matching media items", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    if (filteredItems.isEmpty()) {
                        EmptyRule("No matching media", "Try another filename, album or folder name.")
                    } else {
                        LazyColumn(Modifier.weight(1f)) {
                            items(count = filteredItems.size, key = { filteredItems[it].id }) { index ->
                                val media = filteredItems[index]
                                TextButton(
                                    onClick = { onSelect(media.id); pickerOpen = false },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            if (media.isVideo) Icons.Outlined.Movie else Icons.Outlined.PhotoLibrary,
                                            contentDescription = null,
                                            tint = AuraTokens.Safelight,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            media.displayName ?: "${if (media.isVideo) "Media" else "Image"} #${media.id}",
                                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickerOpen = false }) { Text("CANCEL") } },
        )
    }
}

@Composable
private fun RelationshipPicker(selected: String, allowAll: Boolean = false, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val types = (if (allowAll) listOf("ALL") else emptyList()) + listOf("DERIVED_FROM", "CONTINUATION_OF", "SAME_GENERATION_JOB", "SAME_CHARACTER", "VISUALLY_SIMILAR", "SAME_SCENE")
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Relationship: ${selected.replace('_', ' ')}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            types.forEach { type -> DropdownMenuItem(text = { Text(type.replace('_', ' ')) }, onClick = { onSelect(type); expanded = false }) }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface2), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Text(body, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
        }
    }
}

@Composable
private fun EmptyRule(title: String, message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Text(message, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
        }
    }
}
