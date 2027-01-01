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
import android.provider.Settings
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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.res.stringResource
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
import ai.sakana.aura.gallery.R
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import ai.sakana.aura.gallery.ui.settings.ExportSettingsSection
import ai.sakana.aura.gallery.data.operation.AgentActionOutcomeLedger
import ai.sakana.aura.gallery.data.operation.OperationJob
import ai.sakana.aura.gallery.data.operation.OperationJobStatus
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
import ai.sakana.aura.gallery.platform.AppLocalePreferences
import ai.sakana.aura.gallery.platform.AppThemePreferences
import ai.sakana.aura.gallery.platform.AuraThemeMode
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
    val operationJobsViewModel: OperationJobsViewModel = hiltViewModel()
    val operationJobs by operationJobsViewModel.jobs.collectAsState()
    var colabUrl by remember(colabState.colabUrl) { mutableStateOf(colabState.colabUrl) }
    var colabToken by remember { mutableStateOf("") }
    val exportSettingsStore = remember(context) { ExportSettingsStore(context) }
    var exportSettings by remember(context) { mutableStateOf(exportSettingsStore.load()) }
    val database = remember { context.getDatabasePath("aura_gallery.db") }
    val databaseBytes = remember(database.lastModified()) {
        database.length() + java.io.File(database.path + "-wal").length()
    }
    var showSFaceLicense by remember { mutableStateOf(false) }
    var showRemoteGpuSettings by remember { mutableStateOf(false) }
    val sFaceLicenseText = remember(context) {
        runCatching {
            context.assets.open("model-licenses/OPENCV-SFACE-APACHE-2.0.txt")
                .bufferedReader().use { it.readText() }
        }.getOrElse {
            "Aura bundles the OpenCV Zoo SFace model under Apache License 2.0. The bundled license text could not be loaded."
        }
    }
    val permissionLifecycleOwner = LocalLifecycleOwner.current
    var mediaAccessLevel by remember(context) { mutableStateOf(readMediaAccess(context)) }
    fun notificationPermissionGranted(): Boolean =
        !MediaPermissionPolicy.notificationPermissionRequired(Build.VERSION.SDK_INT) ||
            ContextCompat.checkSelfPermission(context, MediaPermissionPolicy.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    var notificationsAllowed by remember(context) { mutableStateOf(notificationPermissionGranted()) }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        mediaAccessLevel = readMediaAccess(context)
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        notificationsAllowed = notificationPermissionGranted()
    }
    DisposableEffect(permissionLifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mediaAccessLevel = readMediaAccess(context)
                notificationsAllowed = notificationPermissionGranted()
            }
        }
        permissionLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { permissionLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val openPermissionSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            },
        )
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
            SettingsGroup("DEVICE PERMISSIONS")
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                color = AuraTokens.Surface1,
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.Hairline),
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Photos & videos", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(
                                "Required for the on-device gallery, albums, people, search and editing.",
                                color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp,
                            )
                        }
                        Text(
                            when (mediaAccessLevel) {
                                MediaAccessLevel.FULL -> "FULL"
                                MediaAccessLevel.PARTIAL -> "LIMITED"
                                MediaAccessLevel.DENIED -> "NOT GRANTED"
                            },
                            color = if (mediaAccessLevel == MediaAccessLevel.DENIED) AuraTokens.ErrorSoft else AuraTokens.Safelight,
                            fontFamily = JetBrainsMono, fontSize = 8.sp,
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = {
                                if (mediaAccessLevel == MediaAccessLevel.FULL) openPermissionSettings()
                                else mediaPermissionLauncher.launch(
                                    MediaPermissionPolicy.requiredPermissions(Build.VERSION.SDK_INT).toTypedArray(),
                                )
                            },
                        ) {
                            Text(
                                when (mediaAccessLevel) {
                                    MediaAccessLevel.FULL -> "MANAGE ACCESS"
                                    MediaAccessLevel.PARTIAL -> "CHANGE SELECTION"
                                    MediaAccessLevel.DENIED -> "ALLOW ACCESS"
                                },
                                color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp,
                            )
                        }
                    }
                    HorizontalDivider(color = AuraTokens.Hairline)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Notifications", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(
                                "Shows progress and completion for long-running recognition and model downloads.",
                                color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp,
                            )
                        }
                        Text(
                            when {
                                !MediaPermissionPolicy.notificationPermissionRequired(Build.VERSION.SDK_INT) -> "NOT REQUIRED"
                                notificationsAllowed -> "ALLOWED"
                                else -> "NOT ALLOWED"
                            },
                            color = if (notificationsAllowed) AuraTokens.Safelight else AuraTokens.ErrorSoft,
                            fontFamily = JetBrainsMono, fontSize = 8.sp,
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = {
                                if (MediaPermissionPolicy.notificationPermissionRequired(Build.VERSION.SDK_INT) && !notificationsAllowed) {
                                    notificationPermissionLauncher.launch(MediaPermissionPolicy.POST_NOTIFICATIONS)
                                } else {
                                    openPermissionSettings()
                                }
                            },
                        ) {
                            Text(
                                if (notificationsAllowed) "MANAGE NOTIFICATIONS" else "ENABLE NOTIFICATIONS",
                                color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp,
                            )
                        }
                    }
                    HorizontalDivider(color = AuraTokens.Hairline)
                    Text("AUTOMATIC AND LEGACY ACCESS", color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.7.sp)
                    Text(
                        "Internet access is granted by Android at install and is used for model downloads and user-started remote AI jobs. Foreground-service/data-sync permissions are install-time declarations for visible background work. WorkManager adds its wake-lock, network-state and reboot-rescheduling permissions through its library manifest. Android 9 and earlier additionally use legacy read/write storage access for gallery indexing and exports.",
                        color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 14.sp,
                    )
                    Text(
                        "Aura does not need camera, microphone, contacts, phone, Bluetooth or device-location access for its current features. Android controls the final grant; Aura cannot enable a permission without your approval.",
                        color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 14.sp,
                    )
                    TextButton(onClick = openPermissionSettings, modifier = Modifier.align(Alignment.End)) {
                        Text("OPEN ANDROID APP SETTINGS", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                }
            }

            SettingsGroup("LANGUAGE")
            val selectedLanguage = remember(context) { AppLocalePreferences.selectedLanguageTag(context) }
            Text(
                stringResource(R.string.settings_app_language_hint),
                color = AuraTokens.PaperMuted,
                fontFamily = Manrope,
                fontSize = 10.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "" to R.string.settings_language_system,
                    "en" to R.string.settings_language_english,
                    "ja" to R.string.settings_language_japanese,
                ).forEach { (tag, labelRes) ->
                    FilterChip(
                        selected = selectedLanguage == tag,
                        onClick = { AppLocalePreferences.selectLanguage(context, tag) },
                        label = { Text(stringResource(labelRes), fontFamily = Manrope, fontSize = 11.sp) },
                    )
                }
            }
            SettingsGroup("APPEARANCE")
            var selectedThemeMode by remember(context) {
                mutableStateOf(AppThemePreferences.selectedTheme(context))
            }
            Text(
                stringResource(R.string.settings_theme_hint),
                color = AuraTokens.PaperMuted,
                fontFamily = Manrope,
                fontSize = 10.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    AuraThemeMode.SYSTEM to R.string.settings_theme_system,
                    AuraThemeMode.DARK to R.string.settings_theme_dark,
                    AuraThemeMode.LIGHT to R.string.settings_theme_light,
                ).forEach { (mode, labelRes) ->
                    FilterChip(
                        selected = selectedThemeMode == mode,
                        onClick = {
                            if (selectedThemeMode != mode) {
                                selectedThemeMode = mode
                                AppThemePreferences.selectTheme(context, mode)
                            }
                        },
                        label = { Text(stringResource(labelRes), fontFamily = Manrope, fontSize = 11.sp) },
                    )
                }
            }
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

            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("REMOTE GPU", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    Text(
                        if (colabState.colabConnected) "Connected · optional Agent processing"
                        else "Optional compute for supported Agent edits",
                        color = AuraTokens.PaperFaint,
                        fontFamily = Manrope,
                        fontSize = 9.sp,
                    )
                }
                TextButton(onClick = { showRemoteGpuSettings = !showRemoteGpuSettings }) {
                    Text(
                        if (showRemoteGpuSettings) "HIDE" else if (colabState.colabConfigured) "MANAGE" else "CONFIGURE",
                        color = AuraTokens.Safelight,
                        fontFamily = JetBrainsMono,
                        fontSize = 8.sp,
                    )
                }
            }
            if (showRemoteGpuSettings) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                color = AuraTokens.Surface1,
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.Hairline),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Legacy Colab GPU · AI Erase only", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("Not used by Image Studio or Hugging Face image generation", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
                        }
                        Text(
                            if (colabState.colabConnected) "CONNECTED" else if (colabState.colabConfigured) "SAVED" else "OPTIONAL",
                            color = if (colabState.colabConnected) AuraTokens.Safelight else AuraTokens.PaperFaint,
                            fontFamily = JetBrainsMono,
                            fontSize = 8.sp,
                        )
                    }
                    Text(
                        "Connect an already-running legacy Colab GPU tunnel for AI Erase only. Image Studio generation and photo editing now use Hugging Face Spaces.",
                        color = AuraTokens.PaperMuted,
                        fontFamily = Manrope,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                    OutlinedTextField(
                        value = colabUrl,
                        onValueChange = { colabUrl = it.take(300) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Colab tunnel HTTPS URL") },
                        placeholder = { Text("https://xxxx.trycloudflare.com") },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, color = AuraTokens.Paper),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AuraTokens.Safelight,
                            unfocusedBorderColor = AuraTokens.Hairline,
                            focusedLabelColor = AuraTokens.Safelight,
                            unfocusedLabelColor = AuraTokens.PaperFaint,
                        ),
                    )
                    OutlinedTextField(
                        value = colabToken,
                        onValueChange = { colabToken = it.take(256) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(if (colabState.colabConfigured) "Access token (saved token used if blank)" else "Colab access token") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, color = AuraTokens.Paper),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AuraTokens.Safelight,
                            unfocusedBorderColor = AuraTokens.Hairline,
                            focusedLabelColor = AuraTokens.Safelight,
                            unfocusedLabelColor = AuraTokens.PaperFaint,
                        ),
                    )
                    Text(
                        colabState.colabStatus,
                        color = if (colabState.colabConnected) AuraTokens.Safelight else AuraTokens.PaperMuted,
                        fontFamily = JetBrainsMono,
                        fontSize = 8.sp,
                    )
                    colabState.colabStorageError?.let { storageError ->
                        Text("ENCRYPTED CREDENTIAL STORAGE UNAVAILABLE", color = MaterialTheme.colorScheme.error, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        Text(storageError, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp)
                        TextButton(onClick = colabViewModel::retryColabSecureStorage) {
                            Text("RETRY SECURE STORAGE", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                        }
                    }
                    colabState.colabError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { colabViewModel.connectColab(colabUrl, colabToken); colabToken = "" },
                            enabled = !colabState.colabChecking && colabState.colabStorageError == null && colabUrl.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void),
                        ) {
                            if (colabState.colabChecking) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            else Text(if (colabState.colabConfigured) "RECONNECT" else "CONNECT", fontFamily = JetBrainsMono, fontSize = 8.sp)
                        }
                        if (colabState.colabConfigured) {
                            TextButton(onClick = colabViewModel::disconnectColab) {
                                Text("DISCONNECT", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                            }
                        }
                    }
                    Text(
                        "Aura stores the bridge token encrypted on this device. A selected photo and its reviewed mask are sent only when you explicitly start a Colab GPU erase. Disconnect here or stop the Colab runtime to end access.",
                        color = AuraTokens.PaperFaint,
                        fontFamily = Manrope,
                        fontSize = 8.sp,
                        lineHeight = 12.sp,
                    )
                }
            }
            }

            SettingsGroup("STORAGE & BACKUP")
            LocalBackupSettingsSection()
            SettingsRow("Device library", items.size.toString() + " indexed photos/videos · " + Formatter.formatShortFileSize(context, bytes), "ON DEVICE")
            SettingsRow("Database", "Local media index", Formatter.formatShortFileSize(context, databaseBytes))
            SettingsRow("Export folder", "Edited copies are saved here; transparent images use PNG and other images use JPEG.", exportSettings.relativePath)

            SettingsGroup("ACTIVITY & EDITING")
            RecentOperationJobsSection(operationJobs)

            Text("EXPORT DEFAULTS", modifier = Modifier.padding(top = 10.dp, bottom = 4.dp), color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
            ExportSettingsSection(
                settings = exportSettings,
                onChange = { updated ->
                    exportSettings = updated.normalized()
                    exportSettingsStore.save(exportSettings)
                },
            )

            Text("ON-DEVICE ANALYSIS", modifier = Modifier.padding(top = 12.dp, bottom = 4.dp), color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
            SettingsRow("Face grouping", "On-device People suggestions and saved identities are available under Explore. Review suggestions before saving.", "AVAILABLE")
            SettingsRow("Duplicate scan", "Exact SHA-256 and similar-photo scans are available under Optimize. Review each group before moving copies to Trash.", "AVAILABLE")

            SettingsGroup("ABOUT & DIAGNOSTICS")
            SettingsRow(
                "OpenCV Zoo SFace · INT8",
                "Face embedding model. Apache License 2.0. Copyright (C) 2021, Shenzhen Institute of Artificial Intelligence and Robotics for Society.",
                "APACHE-2.0",
            )
            TextButton(
                onClick = { showSFaceLicense = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("READ FULL SFACE LICENSE", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp)
            }

            InfoRule(
                title = "Export complete app log",
                message = "Includes every app log level (verbose, debug, info, warning and error) with retained history. Media URIs and credential-like values are redacted. Android system and other apps' logs are not included. Nothing is shared until you choose a destination.",
                modifier = Modifier.padding(vertical = 8.dp),
                action = "EXPORT ALL LOGS",
                onAction = { shareDiagnosticReport(context) },
            )

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showSFaceLicense) {
        AlertDialog(
            onDismissRequest = { showSFaceLicense = false },
            title = { Text("OpenCV Zoo SFace · Apache 2.0") },
            text = {
                Text(
                    text = sFaceLicenseText,
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    fontFamily = JetBrainsMono,
                    fontSize = 9.sp,
                    lineHeight = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { showSFaceLicense = false }) { Text("DONE") }
            },
        )
    }
}


internal fun shareDiagnosticReport(context: Context) {
    try {
        Timber.i("User requested export of retained app diagnostics")
        val reportFile = DiagnosticReportExporter.create(context)
        val reportUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            reportFile,
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Aura AI Gallery diagnostic report")
            putExtra(Intent.EXTRA_TEXT, "Review the attached diagnostic report before sharing.")
            putExtra(Intent.EXTRA_STREAM, reportUri)
            clipData = ClipData.newUri(context.contentResolver, "Aura diagnostic report", reportUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share diagnostic report"))
    } catch (error: Exception) {
        Timber.e(error, "Unable to create or share diagnostic report")
    }
}

@Composable
private fun FeatureSettingRow(title: String, hint: String, enabled: Boolean) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp)
            .drawBehind {
                drawLine(AuraTokens.Hairline, Offset(0f, size.height - 1.dp.toPx()), Offset(size.width, size.height - 1.dp.toPx()), 1.dp.toPx())
            }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(hint, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp)
            if (!enabled) Text("COMING SOON", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 0.7.sp)
        }
        Switch(checked = enabled, onCheckedChange = null, enabled = enabled)
    }
}


@Composable
private fun AuraAgentSettingsSection(
    state: LocalAgentUiState,
    onMemoryEnabledChange: (Boolean) -> Unit,
    onResponseStyleChange: (AgentResponseStyle) -> Unit,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onClearMemories: () -> Unit,
    onSetSkillEnabled: (String, Boolean) -> Unit,
    onIdleUnloadSecondsChange: (Int) -> Unit,
    onImportCustomModel: (Uri) -> Unit,
    onUseBuiltInModel: () -> Unit,
    onRemoveCustomModel: () -> Unit,
    onUnloadModel: () -> Unit,
) {
    var memoryDraft by remember { mutableStateOf("") }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportCustomModel(uri)
    }
    var confirmClearMemory by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp), color = AuraTokens.Surface1,
        shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, AuraTokens.Hairline)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Saved memory", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Manual notes only; Aura never auto-saves facts from chats. Memory is off by default.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 14.sp)
                }
                Switch(checked = state.memoryEnabled, onCheckedChange = onMemoryEnabledChange)
            }
            Text(if (state.memoryEnabled) "Memory is enabled. Your saved notes may be included in requests sent to the on-device model." else "Saved notes stay on this device and are not included in agent requests while memory is off. Do not store passwords or secrets here.",
                color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp)
            Text("RESPONSE STYLE", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AgentResponseStyle.entries.forEach { style ->
                    FilterChip(selected = state.responseStyle == style, onClick = { onResponseStyleChange(style) },
                        label = { Text(style.name.lowercase().replaceFirstChar { it.uppercase() }, fontFamily = Manrope, fontSize = 9.sp) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AuraTokens.Safelight.copy(alpha = 0.18f),
                            selectedLabelColor = AuraTokens.Safelight, labelColor = AuraTokens.PaperMuted))
                }
            }
            HorizontalDivider(color = AuraTokens.Hairline)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("MEMORY NOTES", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                    Text("${state.memories.size}/${AgentMemoryPolicy.MAX_SAVED_MEMORIES} saved · ${AgentMemoryPolicy.MAX_MEMORY_LENGTH} characters per note", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp)
                }
                if (state.memories.isNotEmpty()) TextButton(onClick = { confirmClearMemory = true }) { Text("CLEAR ALL", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp) }
            }
            OutlinedTextField(value = memoryDraft, onValueChange = { memoryDraft = it.take(AgentMemoryPolicy.MAX_MEMORY_LENGTH) },
                modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                label = { Text("Add a note for Aura") },
                placeholder = { Text("For example: Prefer metric units and concise answers.") },
                supportingText = { Text("${memoryDraft.length}/${AgentMemoryPolicy.MAX_MEMORY_LENGTH}") },
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, color = AuraTokens.Paper),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AuraTokens.Safelight, unfocusedBorderColor = AuraTokens.Hairline,
                    focusedLabelColor = AuraTokens.Safelight, unfocusedLabelColor = AuraTokens.PaperFaint))
            Button(onClick = { onAddMemory(memoryDraft); memoryDraft = "" },
                enabled = memoryDraft.isNotBlank() && state.memories.size < AgentMemoryPolicy.MAX_SAVED_MEMORIES,
                colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void)) {
                Text("SAVE MEMORY NOTE", fontFamily = JetBrainsMono, fontSize = 8.sp)
            }
            if (state.memories.isEmpty()) Text("No saved memory notes yet.", color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp)
            else state.memories.forEach { memory ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(memory.content, Modifier.weight(1f), color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 14.sp)
                    IconButton(onClick = { onDeleteMemory(memory.id) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete memory note", tint = AuraTokens.PaperFaint)
                    }
                }
            }
            
            HorizontalDivider(color = AuraTokens.Hairline)
            Text("LOCAL LANGUAGE MODEL", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Text(
                state.selectedModelName + " · " + if (state.selectedModelSizeBytes > 0L) Formatter.formatShortFileSize(LocalContext.current, state.selectedModelSizeBytes) else if (state.selectedModelIsCustom) "missing file" else AgentModelCatalog.LOCAL_LLM.approximateSizeLabel,
                color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp,
            )
            state.selectedModelManifest?.let { manifest ->
                Text(
                    "SOURCE · ${manifest.sourceDisplayName} · SHA-256 ${manifest.sha256.take(16)}…",
                    color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 7.sp,
                )
                Text(
                    "LiteRT-LM ${manifest.runtimeVersion} · tool calling ${manifest.toolCallingCapability.name.lowercase().replace('_', ' ')}",
                    color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 8.sp,
                )
            }
            Text(
                state.modelRuntimeStatus ?: if (state.isModelReady) "Loaded · CPU · local only" else "Model weights stay on this device after import.",
                color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp,
            )
            Text(
                "Import accepts LiteRT-LM .litertlm files only. GGUF/GGML, ONNX and raw TFLite models need a different inference backend. Aura copies the selected file into app-private storage; the original remains in its source folder, so allow enough free space for one extra copy.",
                color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { modelPicker.launch(arrayOf("*/*")) },
                    enabled = !state.isThinking && !state.isLoadingModel && !state.isImportingModel,
                    colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.Void),
                ) {
                    if (state.isImportingModel) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    else Text("IMPORT .LITERTLM", fontFamily = JetBrainsMono, fontSize = 8.sp)
                }
                if (state.selectedModelIsCustom) {
                    TextButton(onClick = onUseBuiltInModel, enabled = !state.isThinking && !state.isImportingModel) {
                        Text("USE QWEN", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                    TextButton(onClick = onRemoveCustomModel, enabled = !state.isThinking && !state.isImportingModel) {
                        Text("REMOVE", color = MaterialTheme.colorScheme.error, fontFamily = JetBrainsMono, fontSize = 8.sp)
                    }
                }
            }
            if (state.isModelReady) {
                TextButton(onClick = onUnloadModel, enabled = !state.isThinking) {
                    Text("UNLOAD NOW · FREE RAM", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 8.sp)
                }
            }
            state.modelError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp) }
            Text("AUTO-UNLOAD AFTER IDLE", color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.8.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(0 to "Keep", 30 to "30 sec", 90 to "90 sec", 300 to "5 min").forEach { (seconds, label) ->
                    FilterChip(
                        selected = state.idleUnloadSeconds == seconds,
                        onClick = { onIdleUnloadSecondsChange(seconds) },
                        label = { Text(label, fontFamily = Manrope, fontSize = 8.sp) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            HorizontalDivider(color = AuraTokens.Hairline)
            Text("PRELOADED SKILLS", color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
            Text("Built-in guidance is installed locally the first time you open Aura Agent. Skills are reference material, not executable code or permission to bypass confirmations.",
                color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp)
            if (state.agentSkills.isEmpty()) Text("Loading built-in and imported skills…", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 9.sp)
            else state.agentSkills.forEach { skill ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(skill.name, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 10.sp)
                        Text(skill.description, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 8.sp, lineHeight = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Switch(checked = skill.enabled, onCheckedChange = { onSetSkillEnabled(skill.id, it) })
                }
            }
            state.agentSettingsError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontFamily = Manrope, fontSize = 9.sp, lineHeight = 13.sp) }
        }
    }
    if (confirmClearMemory) AlertDialog(
        onDismissRequest = { confirmClearMemory = false },
        title = { Text("Clear saved memory?") },
        text = { Text("This permanently removes all Aura memory notes from this device. Chat history is not affected.") },
        confirmButton = { TextButton(onClick = { onClearMemories(); confirmClearMemory = false }) { Text("CLEAR MEMORY") } },
        dismissButton = { TextButton(onClick = { confirmClearMemory = false }) { Text("CANCEL") } },
    )
}


@Composable
private fun RecentOperationJobsSection(jobs: List<OperationJob>) {
    if (jobs.isEmpty()) {
        Text(
            "No recent gallery activity.",
            color = AuraTokens.PaperFaint,
            fontFamily = Manrope,
            fontSize = 10.sp,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        return
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        jobs.take(5).forEachIndexed { index, job ->
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        job.operation.replace('_', ' ').replace(":", " · "),
                        color = AuraTokens.Paper,
                        fontFamily = Manrope,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        AgentActionOutcomeLedger.displayDetails(job.error, job.message),
                        color = AuraTokens.PaperMuted,
                        fontFamily = Manrope,
                        fontSize = 9.sp,
                        lineHeight = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    job.status.name.replace('_', ' '),
                    color = when (job.status) {
                        OperationJobStatus.SUCCEEDED -> AuraTokens.Safelight
                        OperationJobStatus.PARTIAL -> AuraTokens.AuraA
                        OperationJobStatus.FAILED, OperationJobStatus.INTERRUPTED -> AuraTokens.ErrorSoft
                        OperationJobStatus.RUNNING, OperationJobStatus.QUEUED, OperationJobStatus.SUBMITTING, OperationJobStatus.AWAITING_REVIEW -> AuraTokens.AuraA
                        OperationJobStatus.CANCELLED -> AuraTokens.PaperFaint
                    },
                    fontFamily = JetBrainsMono,
                    fontSize = 8.sp,
                )
            }
            if (index < minOf(jobs.size, 5) - 1) HorizontalDivider(color = AuraTokens.Hairline)
        }
        if (jobs.size > 5) {
            Text(
                "Showing the latest 5 of ${jobs.size} operations.",
                color = AuraTokens.PaperFaint,
                fontFamily = Manrope,
                fontSize = 8.sp,
            )
        }
    }
}
