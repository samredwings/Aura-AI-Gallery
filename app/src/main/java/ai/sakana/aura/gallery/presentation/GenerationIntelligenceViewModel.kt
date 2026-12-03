package ai.sakana.aura.gallery.presentation

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ai.sakana.aura.gallery.data.generation.PngGenerationMetadataReader
import ai.sakana.aura.gallery.data.local.GenerationIntelligenceRepository
import ai.sakana.aura.gallery.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class GenerationIntelligenceViewModel @Inject constructor(
    private val repository: GenerationIntelligenceRepository,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    val characters = repository.observeCharacters().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList(),
    )
    val characterMembers = repository.observeCharacterMembers().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList(),
    )
    val relationships = repository.observeRelationships().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList(),
    )
    val provenance = repository.observeProvenance().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList(),
    )

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    fun createCharacter(name: String) = viewModelScope.launch {
        val id = runCatching { repository.createCharacter(name, null) }.getOrNull()
        _status.value = if (id != null) "Character created" else "Enter a name up to 80 characters"
    }

    fun renameCharacter(id: String, name: String) = viewModelScope.launch {
        _status.value = if (runCatching { repository.renameCharacter(id, name) }.getOrDefault(false)) {
            "Character renamed"
        } else "Character name was not accepted"
    }

    fun deleteCharacter(id: String) = viewModelScope.launch {
        _status.value = if (runCatching { repository.deleteCharacter(id) }.getOrDefault(false)) {
            "Character removed. Original media was kept"
        } else "Character could not be removed"
    }

    fun addCharacterMember(characterId: String, mediaItemId: Long) = viewModelScope.launch {
        _status.value = if (runCatching { repository.addCharacterMember(characterId, mediaItemId) }.getOrDefault(false)) {
            "Media added to character"
        } else "Media could not be added"
    }

    fun removeCharacterMember(characterId: String, mediaItemId: Long) = viewModelScope.launch {
        _status.value = if (runCatching { repository.removeCharacterMember(characterId, mediaItemId) }.getOrDefault(false)) {
            "Character membership removed"
        } else "Membership could not be removed"
    }

    fun createRelationship(from: MediaItem, to: MediaItem, relationshipType: String) = viewModelScope.launch {
        _status.value = when {
            from.id == to.id -> "Choose two different media items"
            runCatching { repository.createRelationship(from.id, to.id, relationshipType) }.getOrDefault(false) ->
                "User-confirmed relationship saved"
            else -> "Relationship could not be saved"
        }
    }

    fun confirmEmbeddedMetadata(mediaItemId: Long) = viewModelScope.launch {
        _status.value = if (runCatching { repository.confirmEmbeddedMetadata(mediaItemId) }.getOrDefault(false)) {
            "Imported metadata marked USER_CONFIRMED"
        } else "Metadata could not be confirmed"
    }

    fun reviewRelationship(id: Long, accepted: Boolean) = viewModelScope.launch {
        val state = if (accepted) "CONFIRMED" else "REJECTED"
        _status.value = if (runCatching { repository.reviewRelationship(id, state) }.getOrDefault(false)) {
            if (accepted) "Suggestion confirmed" else "Suggestion rejected"
        } else "Suggestion could not be updated"
    }

    fun importPngMetadata(item: MediaItem) = viewModelScope.launch {
        if (item.isVideo || item.mimeType != "image/png") {
            _status.value = "Metadata import currently supports PNG images only"
            return@launch
        }
        _status.value = "Reading embedded metadata…"
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(item.contentUri))?.use(PngGenerationMetadataReader()::read)
            }.getOrNull()
        }
        if (parsed == null) {
            _status.value = "No supported ComfyUI or Automatic1111 metadata found"
            return@launch
        }
        val saved = runCatching { repository.saveEmbeddedMetadata(item.id, parsed) }.getOrDefault(false)
        _status.value = if (saved) {
            "Imported ${parsed.providerId} metadata · UNVERIFIED · raw prompt not stored"
        } else "Metadata could not be saved"
    }

    fun clearStatus() {
        _status.value = null
    }
}
