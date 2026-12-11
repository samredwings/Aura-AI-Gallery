package ai.sakana.aura.gallery.data.repository

import ai.sakana.aura.gallery.data.local.MediaItemEntity
import ai.sakana.aura.gallery.data.local.MediaItemRefreshState

/**
 * Preserves user-owned state across a successful MediaStore refresh.
 * Content hashes are reused only while both size and modification timestamp are unchanged.
 */
internal object MediaStoreRefreshMerger {
    fun merge(
        freshItems: List<MediaItemEntity>,
        existingByUri: Map<String, MediaItemRefreshState>,
    ): List<MediaItemEntity> = freshItems.map { fresh ->
        val existing = existingByUri[fresh.contentUri]
        val contentUnchanged = existing?.let {
            it.sizeBytes == fresh.sizeBytes &&
                it.dateModifiedEpochMillis == fresh.dateModifiedEpochMillis
        } == true
        fresh.copy(
            id = existing?.id ?: 0L,
            isFavorite = existing?.isFavorite ?: false,
            isAvailable = true,
            isTrashed = existing?.isTrashed ?: false,
            trashedAtEpochMillis = existing?.trashedAtEpochMillis ?: 0L,
            sha256Hash = existing?.takeIf { contentUnchanged }?.sha256Hash,
            perceptualHash = existing?.takeIf { contentUnchanged }?.perceptualHash,
        )
    }

    /**
     * Avoid REPLACE writes for media rows whose complete persisted representation did not change.
     * Room invalidates observers on writes, so skipping unchanged rows prevents needless gallery
     * recompositions and database churn on every incremental refresh.
     */
    fun changedItems(
        mergedItems: List<MediaItemEntity>,
        existingByUri: Map<String, MediaItemEntity>,
    ): List<MediaItemEntity> = mergedItems.filter { existingByUri[it.contentUri] != it }

    fun countNew(
        freshItems: List<MediaItemEntity>,
        existingByUri: Map<String, MediaItemRefreshState>,
    ): Int = freshItems.count { it.contentUri !in existingByUri }
}
