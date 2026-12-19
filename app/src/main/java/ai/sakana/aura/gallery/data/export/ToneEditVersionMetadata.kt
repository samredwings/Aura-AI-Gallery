package ai.sakana.aura.gallery.data.export

import ai.sakana.aura.gallery.data.local.MediaVersionEntity
import ai.sakana.aura.gallery.domain.editing.EditParams
import ai.sakana.aura.gallery.domain.editing.EditorCropRules
import ai.sakana.aura.gallery.domain.editing.NormalizedCropRect

/** Builds local version-history metadata for a tone-edited derivative. */
internal object ToneEditVersionMetadata {
    const val MODEL_ID = "aura-tone-color-matrix-v1"
    private const val MAX_PROMPT_LENGTH = 2_000

    fun create(
        sourceContentUri: String,
        versionContentUri: String,
        params: EditParams,
        rotationDegrees: Int,
        cropAspectRatio: Float?,
        createdAtEpochMillis: Long,
        cropNormalizedRect: NormalizedCropRect? = null,
    ): MediaVersionEntity {
        require(sourceContentUri.isNotBlank()) { "The original photo URI is required." }
        require(versionContentUri.isNotBlank()) { "The edited copy URI is required." }
        require(sourceContentUri != versionContentUri) { "An edited version must be a separate file." }
        require(createdAtEpochMillis >= 0L) { "The version timestamp cannot be negative." }
        require(cropAspectRatio == null || cropAspectRatio.isFinite() && cropAspectRatio > 0f) {
            "The crop aspect ratio must be a positive finite number."
        }
        require(cropNormalizedRect == null || cropNormalizedRect.clamped() != null) {
            "The freeform crop rectangle is invalid or too small."
        }
        val prompt = buildString {
            append(EditMetadataJson.build("Custom edit", params))
            append("; rotation=")
            append(EditorCropRules.normalizeRotation(rotationDegrees))
            append("; cropAspectRatio=")
            append(cropAspectRatio?.let { String.format(java.util.Locale.US, "%.4f", it) } ?: "none")
            append("; cropRect=")
            append(cropNormalizedRect?.let {
                String.format(java.util.Locale.US, "%.4f,%.4f,%.4f,%.4f", it.left, it.top, it.right, it.bottom)
            } ?: "none")
        }
        require(prompt.length <= MAX_PROMPT_LENGTH) { "Tone edit metadata is too large." }
        return MediaVersionEntity(
            sourceContentUri = sourceContentUri,
            versionContentUri = versionContentUri,
            operation = "TONE_EDIT",
            prompt = prompt,
            modelId = MODEL_ID,
            createdAtEpochMillis = createdAtEpochMillis,
        )
    }
}
