package ai.sakana.aura.gallery.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun LocalBackupSettingsSection(viewModel: LocalBackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    var exportPassword by remember { mutableStateOf("") }
    var restorePassword by remember { mutableStateOf("") }
    var showExportDialog by remember { mutableStateOf(false) }
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }

    val exportDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.aura.gallery.backup"),
    ) { uri ->
        if (uri != null) viewModel.export(uri, exportPassword.toCharArray())
        exportPassword = ""
    }
    val importDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        restoreUri = uri
        if (uri != null) confirmRestore = true
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("LOCAL ENCRYPTED BACKUP", modifier = Modifier.fillMaxWidth())
        Text("Export or restore Aura's app database using a password-encrypted file. This includes favourites, Trash state, AI Sets, edit history, People, Agent memory and settings stored in Room. Original photos/videos stay in MediaStore and are not copied. Keep the password safe; it cannot be recovered.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { showExportDialog = true }, enabled = !state.isBusy) { Text("EXPORT BACKUP") }
            Button(onClick = { importDocument.launch(arrayOf("*/*")) }, enabled = !state.isBusy) { Text("RESTORE BACKUP") }
        }
        if (state.isBusy) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator()
            Text("Processing encrypted backup…")
        }
        state.message?.let { Text(it) }
    }

    if (showExportDialog) AlertDialog(
        onDismissRequest = { showExportDialog = false; exportPassword = "" },
        title = { Text("Create encrypted backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Use at least 12 characters. The password is used only for this export and is not saved by Aura.")
                OutlinedTextField(
                    value = exportPassword,
                    onValueChange = { exportPassword = it },
                    label = { Text("Backup password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                showExportDialog = false
                val name = "AuraGallery-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.aura"
                exportDocument.launch(name)
            }, enabled = exportPassword.length >= 12) { Text("CHOOSE FILE") }
        },
        dismissButton = { TextButton(onClick = { showExportDialog = false; exportPassword = "" }) { Text("CANCEL") } },
    )

    if (confirmRestore && restoreUri != null) AlertDialog(
        onDismissRequest = { confirmRestore = false; restoreUri = null; restorePassword = "" },
        title = { Text("Restore Aura database?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Restoring replaces all current Aura database records with the backup. This does not restore or delete original photos/videos. The database schema must match this app version. Export a fresh backup first if you need a rollback point.")
                OutlinedTextField(
                    value = restorePassword,
                    onValueChange = { restorePassword = it },
                    label = { Text("Backup password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val uri = restoreUri ?: return@TextButton
                confirmRestore = false
                viewModel.restore(uri, restorePassword.toCharArray())
                restorePassword = ""
                restoreUri = null
            }, enabled = restorePassword.length >= 12) { Text("RESTORE DATABASE") }
        },
        dismissButton = { TextButton(onClick = { confirmRestore = false; restoreUri = null; restorePassword = "" }) { Text("CANCEL") } },
    )
}
