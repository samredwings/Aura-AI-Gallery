package ai.sakana.aura.gallery.presentation

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ai.sakana.aura.gallery.data.generation.PngGenerationMetadataReader
import ai.sakana.aura.gallery.data.local.GenerationIntelligenceRepository
import ai.sakana.aura.gallery.data.local.GenerationVisualFeatureEntity
import ai.sakana.aura.gallery.data.local.VIDEO_KEYFRAME_FEATURE_MODEL_ID
import ai.sakana.aura.gallery.data.recognition.OnDeviceMediaAnalyzer
import ai.sakana.aura.gallery.data.recognition.MediaAnalysisSkippedException
import ai.sakana.aura.gallery.data.recognition.SceneVectorCodec
import ai.sakana.aura.gallery.data.recognition.VideoFrameExtractor
import ai.sakana.aura.gallery.data.recognition.analyzeVideoFramesWithDedup
import ai.sakana.aura.gallery.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VideoKeyframeIndexState(
    val isRunning: Boolean = false,
    val processedVideos: Int = 0,
    val totalVideos: Int = 0,
    val indexedVideos: Int = 0,
    val indexedKeyframes: Int = 0,
    val skippedVideos: Int = 0,
    val failedVideos: Int = 0,
    val currentVideoNumber: Int = 0,
    val currentVideoName: String? = null,
    val stage: String? = null,
)

@HiltViewModel
class GenerationIntelligenceViewModel @Inject constructor(
    private val repository: GenerationIntelligenceRepository,
    private val mediaAnalyzer: OnDeviceMediaAnalyzer,
    private val videoFrameExtractor: VideoFrameExtractor,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    val characters = repository.observeCharacters().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList(),
    )
    val characterMembers = repository.observeCharacterMembers().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList(),
    )
    val characterReferences = repository.observeCharacterReferences().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList(),
    )
    val relationships = repository.observeRelationships().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList(),
    )
    val provenance = repository.observeProvenance().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList(),
    )
    val videoKeyframeCount = repository.observeVideoKeyframeCount().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), 0,
    )

    private val _videoKeyframeIndexState = MutableStateFlow(VideoKeyframeIndexState())
    val videoKeyframeIndexState: StateFlow<VideoKeyframeIndexState> = _videoKeyframeIndexState.asStateFlow()
    private var videoKeyframeIndexJob: Job? = null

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

    fun addCharacterReference(characterId: String, mediaItemId: Long, primary: Boolean = false) = viewModelScope.launch {
        val role = if (primary) ai.sakana.aura.gallery.domain.generation.CharacterReferenceRole.PRIMARY
            else ai.sakana.aura.gallery.domain.generation.CharacterReferenceRole.SUPPORTING
        _status.value = if (runCatching { repository.addCharacterReference(characterId, mediaItemId, role) }.getOrDefault(false)) {
            if (primary) "Primary reference image saved" else "Supporting reference image saved"
        } else "Add this image to the character group before marking it as a reference"
    }

    fun setCharacterReferencePrimary(characterId: String, mediaItemId: Long) = viewModelScope.launch {
        _status.value = if (runCatching {
                repository.setCharacterReferenceRole(
                    characterId,
                    mediaItemId,
                    ai.sakana.aura.gallery.domain.generation.CharacterReferenceRole.PRIMARY,
                )
            }.getOrDefault(false)
        ) "Primary reference changed" else "Primary reference could not be changed"
    }

    fun removeCharacterReference(characterId: String, mediaItemId: Long) = viewModelScope.launch {
        _status.value = if (runCatching { repository.removeCharacterReference(characterId, mediaItemId) }.getOrDefault(false)) {
            "Reference removed; character membership and original image were kept"
        } else "Reference could not be removed"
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
            