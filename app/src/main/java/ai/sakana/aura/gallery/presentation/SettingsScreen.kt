package ai.sakana.aura.gallery.presentation

import android.content.ClipData
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.content.Context
import androidx.hilt.navigation.compose.hiltViewModel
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import ai.sakana.aura.gallery.ui.settings.ExportSettingsSection
import ai.sakana.aura.gallery.data.export.ExportSettingsStore
import ai.sakana.aura.gallery.diagnostics.DiagnosticReportExporter
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.AuraToneColorMatrix
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.data.agent.AgentModelCatalog
import ai.sakana.aura.gallery.domain.agent.AgentMemoryPolicy
import ai.sakana.aura.gallery.domain.agent.AgentResponseStyle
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
internal fun SettingsScreen(context: Context, items: List<MediaItem>, onBack: () -> Unit) {
    val bytes = remember(items) { items.sumOf { it.sizeBytes.coerceAtLeast(0L) } }
    val colabViewModel: LocalAgentViewModel = hiltViewModel()
    val colabState by colabViewModel.state.collectAsState()
    var colabUrl by remember(colabState.colabUrl) { mutableStateOf(colabState.colabUrl) }
    var colabToken by remember { mutableStateOf("") }
    val exportSettingsStore = remember(context) { ExportSettingsStore(context) }
    var exportSettings by remember(context) { mutableStateOf(exportSettingsStore.load()) }
    val database = remember { context.getDatabasePath("aura_gallery.db") }
    val databaseBytes = remember(database.lastModified()) {
        database.length() + java.io.File(database.path + "-wal").length()
    }
    var showSFaceLicense by remember { mutableStateOf(false) }
    val sFaceLicenseText = remember(context) {
        runCatching {
            context.assets.open("model-licenses/OPENCV-SFACE-APACHE-2.0.txt")
                .bufferedReader().use { it.readText() }
        }.getOrElse {
            "Aura bundles the OpenCV Zoo SFace model under Apache License 2.0. The bundled license text could not be loaded."
        }
    }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(AuraTokens.Void)) {
        Row(
            Modifier.fillMaxWidth().height(58.dp).padding(start = 4.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Go back", tint = AuraTokens.Paper)
            }
            Column(Modifier.weight(1f)) {
                Text("Settings", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("BUILD · ${BuildConfig.VERSION_NAME}", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 0.7.sp)
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
        ) {
            SettingsGroup("AURA AGENT")
            AuraAgentSettingsSection(
                state = colabState,
                onMemoryEnabledChange = colabViewModel::setMemoryEnabled,
                onResponseStyleChange = colabViewModel::setResponseStyle,
                onAddMemory = colabViewModel::addMemory,
                onDeleteMemory = colabViewModel::deleteMemory,
                onClearMemories = colabViewModel::clearMemories,
                onSetSkillEnabled = colabViewModel::setSkillEnabled,
                onIdleUnloadSecondsChange = colabViewModel::setIdleUnloadSeconds,
                onImportCustomModel = colabViewModel::importCustomModel,
                onUseBuiltInModel = colabViewModel::useBuiltInModel,
                onRemoveCustomModel = colabViewModel::removeCustomModel,
                onUnloadModel = colabViewModel::unloadModel,
            )

            SettingsGroup("BACKUP")
            LocalBackupSettingsSection()
            FeatureSettingRow(
                title = "Google Drive",
                hint = "No sign-in, upload or sync job is configured. Media remains on this device.",
                enabled = FeatureFlags.cloudBackupEnabled,
            )
            FeatureSettingRow(
                title = "MEGA",
                hint = "Cloud backup is not conne