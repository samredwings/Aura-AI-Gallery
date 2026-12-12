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
                Text(status.orEmpty(), color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 11.sp, modifier = Modifier.wei