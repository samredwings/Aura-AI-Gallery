package ai.sakana.aura.gallery.presentation

import android.content.ClipData
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import ai.sakana.aura.gallery.BuildConfig
import ai.sakana.aura.gallery.diagnostics.DiagnosticReportExporter
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.AuraToneColorMatrix
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.recognition.AiSet
import ai.sakana.aura.gallery.domain.recognition.AiSetRules
import ai.sakana.aura.gallery.domain.recognition.DetectedFace
import ai.sakana.aura.gallery.domain.recognition.PersonCluster
import ai.sakana.aura.gallery.domain.recognition.SceneCluster
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import ai.sakana.aura.gallery.platform.MediaPermissionPolicy
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import timber.log.Timber

@Composable
internal fun AlbumsScreen(
    items: List<MediaItem>,
    customAlbums: List<ai.sakana.aura.gallery.domain.grouping.MediaAlbum>,
    onCreateCustomAlbum: (String) -> Unit,
    onOpenAlbum: (ai.sakana.aura.gallery.domain.grouping.MediaAlbum) -> Unit,
    onRecentlyDeleted: () -> Unit,
    deletedCount: Int,
    onMore: () -> Unit,
    onOpenGenerationIntelligence: () -> Unit,
) {
    val albums = remember(items) { ai.sakana.aura.gallery.domain.grouping.GalleryCollectionGrouping.buildAlbums(items) }
    val displayedAlbums = remember(albums, customAlbums) { albums + customAlbums }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newAlbumName by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Albums", Modifier.weight(1f), color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Create album", tint = AuraTokens.PaperMuted)
            }
            IconButton(onClick = onMore) { Icon(Icons.Outlined.MoreVert, "More options", tint = AuraTokens.PaperMuted) }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp)).background(AuraTokens.Surface1)
                .clickable(onClick = onOpenGenerationIntelligence).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = AuraTokens.Safelight, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Smart Collections", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("People, Characters, Generation Sets and Sequences", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = AuraTokens.PaperFaint)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(displayedAlbums, key = { album -> album.stableKey }) { album ->
                Column(Modifier.clickable { onOpenAlbum(album) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(3.dp)).background(AuraTokens.Surface1)) {
                        album.items.firstOrNull()?.let { cover ->
                            AsyncImage(model = cover.contentUri.toUri(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } ?: Icon(
                            if (album.customAlbumId != null) Icons.Outlined.Folder else Icons.Outlined.Collections,
                            contentDescription = null,
                            tint = AuraTokens.PaperFaint,
                            modifier = Modifier.align(Alignment.Center).size(34.dp),
                        )
                        if (album.title == "Videos") Icon(Icons.Outlined.PlayCircleOutline, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(22.dp))
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(album.title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${album.items.size} items", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).clip(RoundedCornerShape(14.dp)).background(AuraTokens.Surface1)) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onRecentlyDeleted).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.DeleteOutline, null, tint = AuraTokens.PaperMuted)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("Recently deleted", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("$deletedCount items · recoverable in Aura", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
                }
                Icon(Icons.Outlined.ChevronRight, null, tint = AuraTokens.PaperFaint)
            }
        }
    }
    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create album") },
            text = {
                OutlinedTextField(
                    value = newAlbumName,
                    onValueChange = { newAlbumName = it.take(60) },
                    singleLine = true,
                    label = { Text("Album name") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newAlbumName.isNotBlank(),
                    onClick = {
                        onCreateCustomAlbum(newAlbumName)
                        newAlbumName = ""
                        showCreateDialog = false
                    },
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun AlbumDetailScreen(
    album: ai.sakana.aura.gallery.domain.grouping.MediaAlbum,
    allMediaItems: List<MediaItem>,
    onBack: () -> Unit,
    onOpen: (MediaItem) -> Unit,
    onRenameCustomAlbum: (String, String) -> Unit,
    onDeleteCustomAlbum: (String) -> Unit,
    onReplaceCustomAlbumMedia: (String, List<String>) -> Unit,
) {
    val customAlbumId = album.customAlbumId
    var showManageDialog by remember(customAlbumId) { mutableStateOf(false) }
    var showRenameDialog by remember(customAlbumId, album.title) { mutableStateOf(false) }
    var showDeleteDialog by remember(customAlbumId) { mutableStateOf(false) }
    var renameValue by remember(customAlbumId, album.title) { mutableStateOf(album.title) }
    var menuExpanded by remember(customAlbumId) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to albums", tint = AuraTokens.Paper) }
            Column(Modifier.weight(1f)) {
                Text(album.title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("${album.items.size} items", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
            }
            if (customAlbumId != null) {
                IconButton(onClick = { showManageDialog = true }) {
                    Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Manage album photos", tint = AuraTokens.Paper)
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Album options", tint = AuraTokens.Paper)
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Rename album") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                            onClick = { menuExpanded = false; renameValue = album.title; showRenameDialog = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete album") },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) },
                            onClick = { menuExpanded = false; showDeleteDialog = true },
                        )
                    }
                }
            }
        }
        if (album.items.isEmpty()) EmptyIndexState("No media yet", "Add photos or videos to this album from Manage photos.")
        else DateGroupedMediaGrid(album.items, onOpen = onOpen)
    }
    if (customAlbumId != null && showManageDialog) {
        CustomAlbumMembersDialog(
            album = album,
            availableItems = allMediaItems,
            onDismiss = { showManageDialog = false },
            onSave = { uris ->
                onReplaceCustomAlbumMedia(customAlbumId, uris)
                showManageDialog = false
            },
        )
    }
    if (customAlbumId != null && showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename album") },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it.take(60) },
                    singleLine = true,
                    label = { Text("Album name") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameValue.isNotBlank(),
                    onClick = {
                        onRenameCustomAlbum(customAlbumId, renameValue)
                        showRenameDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } },
        )
    }
    if (customAlbumId != null && showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete album?") },
            text = { Text("Only this album and its membership list will be deleted. Your photos and videos will stay in the gallery.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCustomAlbum(customAlbumId)
                        showDeleteDialog = false
                        onBack()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CustomAlbumMembersDialog(
    album: ai.sakana.aura.gallery.domain.grouping.MediaAlbum,
    availableItems: List<MediaItem>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    // Keep any album members that are currently outside the permission-visible gallery untouched.
    var selectedUris by remember(album.customAlbumId, album.customMemberUris) {
        mutableStateOf(album.customMemberUris.toSet())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage photos") },
        text = {
            Column {
                Text("Choose the gallery items to keep in this album.", color = AuraTokens.PaperMuted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                if (availableItems.isEmpty()) {
                    Text("No currently accessible media is available.", color = AuraTokens.PaperFaint)
                } else {
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(availableItems, key = { it.contentUri }) { item ->
                            val checked = item.contentUri in selectedUris
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    selectedUris = if (checked) selectedUris - item.contentUri else selectedUris + item.contentUri
                                }.padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AsyncImage(
                                    model = item.contentUri.toUri(),
                                    contentDescription = null,
                                    modifier = Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                Text(
                                    item.displayName?.takeIf(String::isNotBlank) ?: item.contentUri.substringAfterLast('/'),
                                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                                    color = AuraTokens.Paper,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 12.sp,
                                )
                                Checkbox(checked = checked, onCheckedChange = { enabled ->
                                    selectedUris = if (enabled) selectedUris + item.contentUri else selectedUris - item.contentUri
                                })
                            }
                        }
                    }
                }
                Text("${selectedUris.size} selected", color = AuraTokens.PaperFaint, fontSize = 11.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(selectedUris.toList()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
