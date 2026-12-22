package ai.sakana.aura.gallery.presentation

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ai.sakana.aura.gallery.data.generation.PngGenerationMetadataReader
import ai.sakana.aura.gallery.data.local.GenerationIntelligenceRepository
import ai.sakana.aura.gallery.data.local.GenerationVisualFeatureEntity
import ai.sakana.aura.gallery.data.local.VIDEO_KEYFRAME_FEATURE_MODEL_ID
import ai.sakana.aura.gallery.data.recognition.MediaAnalysisSkippedException
import ai.sakana.aura.gallery.data.recognition.OnDeviceMediaAnalyzer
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
import timber.log.Timber

data class VideoKeyframeIndexState(
    val isRunning: Boolean = false,
    val processedVideos: Int = 0,
    val totalVideos: Int = 0,
    val indexedVideos: Int = 0,
    val indexedKeyframes: Int = 0,
    val skippedVideos: Int = 0,
    val failedVideos: Int = 0,
    val currentVideoLabel: String? = null,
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
    private val videoIndexPreferences = context.getSharedPreferences(VIDEO_INDEX_PREFERENCES, Context.MODE_PRIVATE)
    private var lastProcessedVideoUri: String? = videoIndexPreferences.getString(KEY_LAST_PROCESSED_VIDEO_URI, null)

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
            "Imported metadata marked USER_CONFIRMED"
        } else "Metadata could not be confirmed"
    }

    fun reviewRelationship(id: Long, accepted: Boolean) = viewModelScope.launch {
        val state = if (accepted) "CONFIRMED" else "REJECTED"
        _status.value = if (runCatching { repository.reviewRelationship(id, state) }.getOrDefault(false)) {
            if (accepted) "Suggestion confirmed" else "Suggestion rejected"
        } else "Suggestion could not be updated"
    }

    /**
     * Indexes up to six scene-change-deduplicated keyframes per permitted video.
     * Features remain attached to the original video row and are not gallery media.
     */
    fun indexVideoKeyframes(items: List<MediaItem>) {
        if (_videoKeyframeIndexState.value.isRunning) return
        videoKeyframeIndexJob = viewModelScope.launch {
            val allVideos = withContext(Dispatchers.IO) {
                items.asSequence()
                    .filter(videoFrameExtractor::isValidVideoSource)
                    .distinctBy(MediaItem::contentUri)
                    .toList()
            }
            if (allVideos.isEmpty()) {
                _status.value = "No accessible videos are available for keyframe indexing"
                return@launch
            }
            val videosByUri = allVideos.associateBy(MediaItem::contentUri)
            val batchUris = VideoIndexBatchPolicy.nextBatch(
                videoUris = allVideos.map(MediaItem::contentUri),
                lastProcessedUri = lastProcessedVideoUri,
                batchSize = MAX_VIDEOS_PER_INDEX_RUN,
            )
            val videos = batchUris.mapNotNull(videosByUri::get)
            _videoKeyframeIndexState.value = VideoKeyframeIndexState(isRunning = true, totalVideos = videos.size)
            var indexedVideos = 0
            var indexedKeyframes = 0
            var skippedVideos = 0
            var failedVideos = 0
            var firstSkippedReason: String? = null
            var firstFailure: String? = null
            try {
                withContext(Dispatchers.IO) {
                    videos.forEachIndexed { index, item ->
                        val label = "Video ${index + 1}"
                        _videoKeyframeIndexState.value = _videoKeyframeIndexState.value.copy(
                            currentVideoLabel = label,
                            stage = "Checking video source",
                        )
                        try {
                            val fingerprint = videoSourceFingerprint(item)
                            val existing = repository.getVideoKeyframes(item.id)
                            if (existing.isNotEmpty() && existing.all { it.sourceFingerprint == fingerprint }) {
                                skippedVideos++
                            } else if (!videoFrameExtractor.isEligibleForInitialAnalysis(item)) {
                                skippedVideos++
                                if (firstSkippedReason == null) {
                                    firstSkippedReason = "$label: exceeds the 500 MB or 10-minute initial-index limit"
                                }
                            } else {
                                val vectors = mediaAnalyzer.analyzeVideoFramesWithDedup(
                                    item = item,
                                    videoFrameExtractor = videoFrameExtractor,
                                    embedSceneBitmap = mediaAnalyzer::embedSceneFrame,
                                    onStage = { stage ->
                                        _videoKeyframeIndexState.value = _videoKeyframeIndexState.value.copy(stage = stage)
                                    },
                                )
                                if (vectors.isEmpty()) {
                                    skippedVideos++
                                    if (firstSkippedReason == null) firstSkippedReason = "$label: no readable keyframes were extracted"
                                } else {
                                    val analyzedAt = System.currentTimeMillis()
                                    val records = vectors.map { vector ->
                                        GenerationVisualFeatureEntity(
                                            mediaItemId = item.id,
                                            featureModelId = VIDEO_KEYFRAME_FEATURE_MODEL_ID,
                                            subjectIndex = 0,
                                            frameTimeMillis = vector.timestampMillis,
                                            sourceFingerprint = fingerprint,
                                            vectorBytes = SceneVectorCodec.encode(vector.vector),
                                            dimensions = vector.vector.size,
                                            analyzedAtEpochMillis = analyzedAt,
                                        )
                                    }
                                    if (repository.saveVideoKeyframes(item.id, fingerprint, records)) {
                                        indexedVideos++
                                        indexedKeyframes += records.size
                                    } else {
                                        failedVideos++
                                        if (firstFailure == null) firstFailure = "$label: extracted features failed validation before saving"
                                    }
                                }
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (skipped: MediaAnalysisSkippedException) {
                            skippedVideos++
                            if (firstSkippedReason == null) {
                                firstSkippedReason = "$label: ${skipped.message ?: "source is not eligible for initial analysis"}"
                            }
                        } catch (error: Exception) {
                            failedVideos++
                            val detail = error.message?.takeIf(String::isNotBlank) ?: error::class.simpleName.orEmpty()
                            if (firstFailure == null) firstFailure = "$label: $detail"
                            Timber.w(error, "Video keyframe indexing failed for %s", label)
                        }
                        // Advance only after an item has completed, including a handled failure.
                        // If the app is closed mid-video, that item is safely retried next time.
                        lastProcessedVideoUri = item.contentUri
                        videoIndexPreferences.edit().putString(KEY_LAST_PROCESSED_VIDEO_URI, lastProcessedVideoUri).apply()
                        _videoKeyframeIndexState.value = VideoKeyframeIndexState(
                            isRunning = true,
                            processedVideos = index + 1,
                            totalVideos = videos.size,
                            indexedVideos = indexedVideos,
                            indexedKeyframes = indexedKeyframes,
                            skippedVideos = skippedVideos,
                            failedVideos = failedVideos,
                            currentVideoLabel = label,
                            stage = "Completed",
                        )
                    }
                }
                val batchNote = if (allVideos.size > videos.size) " · batch ${videos.size} of ${allVideos.size}; run again for the next batch" else ""
                val skippedNote = firstSkippedReason?.let { " · First skipped: ${it.take(140)}" }.orEmpty()
                val failureNote = firstFailure?.let { " · First error: ${it.take(140)}" }.orEmpty()
                _status.value = "Video index complete: $indexedVideos videos · $indexedKeyframes keyframes · $skippedVideos skipped · $failedVideos failed$batchNote$skippedNote$failureNote"
            } finally {
                _videoKeyframeIndexState.value = _videoKeyframeIndexState.value.copy(
                    isRunning = false,
                    currentVideoLabel = null,
                    stage = null,
                )
                videoKeyframeIndexJob = null
            }
        }
    }

    fun cancelVideoKeyframeIndex() {
        videoKeyframeIndexJob?.cancel()
        _status.value = "Video keyframe indexing cancelled. Completed records were kept."
    }

    private fun videoSourceFingerprint(item: MediaItem): String {
        val sourceMetadata = listOf(
            item.contentUri,
            item.sizeBytes,
            item.dateModifiedEpochMillis,
            item.width,
            item.height,
            item.durationMillis,
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(sourceMetadata.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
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

    private companion object {
        const val MAX_VIDEOS_PER_INDEX_RUN = 100
        const val VIDEO_INDEX_PREFERENCES = "generation_video_index"
        const val KEY_LAST_PROCESSED_VIDEO_URI = "last_processed_video_uri"
    }
}
