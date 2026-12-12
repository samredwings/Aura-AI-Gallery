package ai.sakana.aura.gallery.presentation

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ai.sakana.aura.gallery.data.backup.EncryptedRoomBackupManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class LocalBackupUiState(
    val isBusy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
)

@HiltViewModel
internal class LocalBackupViewModel @Inject constructor(
    private val backupManager: EncryptedRoomBackupManager,
) : ViewModel() {
    private val _state = MutableStateFlow(LocalBackupUiState())
    val state = _state.asStateFlow()

    fun export(uri: Uri, password: CharArray) = runBackup(password) {
        backupManager.exportTo(uri, password)
        LocalBackupUiState(message = "Encrypted Aura database backup saved. Original photos and videos remain in your gallery and are not copied.")
    }

    fun restore(uri: Uri, password: CharArray) = runBackup(password) {
        backupManager.restoreFrom(uri, password)
        LocalBackupUiState(message = "Aura database backup restored. Refresh your gallery to rescan available media.")
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null, isError = false)
    }

    private fun runBackup(password: CharArray, operation: suspend () -> LocalBackupUiState) {
        if (_state.value.isBusy) {
            password.fill('\u0000')
            return
        }
        _state.value = LocalBackupUiState(isBusy = true)
        viewModelScope.launch {
            try {
                _state.value = operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.value = LocalBackupUiState(
                    message = error.message ?: "The backup operation could not be completed.",
                    isError = true,
                )
            } finally {
                password.fill('\u0000')
                if (_state.value.isBusy) _state.value = LocalBackupUiState()
            }
        }
    }
}
