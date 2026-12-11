package ai.sakana.aura.gallery.data.export

import ai.sakana.aura.gallery.data.local.MediaVersionEntity

/** Builds an audit record when an older derivative is restored as a fresh MediaStore copy. */
internal object MediaVersionRestoreMetadata {
    const val MODEL_ID = "aura-version-restore-v1"

    fun create(
        sourceContentUri: String,
        restoredContentUri: String,
        restoredFrom: MediaVersionEntity,
        createdAtEpochMillis: Long,
        allowAncestorVersion: Boolean = false,
    ): MediaVersionEntity {
        require(sourceContentUri.isNotBlank()) { "The original media URI is required." }
        require(restoredContentUri.isNotBlank()) { "The restored copy URI is required." }
        require(allowAncestorVersion || sourceContentUri == restoredFrom.sourceContentUri) {
            "The selected version belongs to a different original item."
        }
        require(restoredContentUri != sourceContentUri) {
            "A restored version must never overwrite the original media."
        }
        require(restoredContentUri != restoredFrom.versionContentUri) {
            "A restored version must be a new copy, not the existing derivative."
        }
        require(createdAtEpochMillis >= 0L) { "The restore timestamp cannot be negative." }

        return MediaVersionEntity(
            sourceContentUri = sourceContentUri,
            versionContentUri = restoredContentUri,
            operation = "RESTORE_VERSION",
            prompt = if (restoredFrom.operation == "ORIGINAL") "original-source" else restoredFrom.id.toString(),
            modelId = MODEL_ID,
            createdAtEpochMillis = createdAtEpochMillis,
        )
    }
}
