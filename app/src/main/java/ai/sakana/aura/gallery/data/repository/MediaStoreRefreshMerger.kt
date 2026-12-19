package ai.sakana.aura.gallery.data.repository

import ai.sakana.aura.gallery.data.local.MediaItemEntity

/**
 * Preserves user-owned state across a successful MediaStore refresh.
 * Content hashes are reused only while both size and modification timestamp are unchanged.
 */
internal object MediaStoreRefreshMerger {
    fun merge(
        freshItems: List<MediaItemEntity>,
        existingByUri: Map<String, MediaItemEntity>,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): List<MediaItemEntity> = freshItems.map { fresh ->
        mergeOne(fresh, existingByUri[fresh.contentUri], nowEpochMillis)
    }

    /**
     * Avoid REPLACE writes for media rows whose complete persisted representation did not change.
     * Room invalidates observers on writes, so skipping unchanged rows prevents needless gallery
     * recompositions and database churn on every incremental refresh.
     */
    fun changedItems(
        freshItems: List<MediaItemEntity>,
        existingByUri: Map<String, MediaItemEntity>,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): List<MediaItemEntity> = buildList {
        freshItems.forEach { fresh ->
            val existing = existingByUri[fresh.contentUri]
            val merged = mergeOne(fresh, existing, nowEpochMillis)
            if (existing != merged) add(merged)
        }
    }

    private fun mergeOne(
        fresh: MediaItemEntity,
        existing: MediaItemEntity?,
        nowEpochMillis: Long,
    ): MediaItemEntity {
        val contentUnchanged = existing?.let {
            it.sizeBytes == fresh.sizeBytes &&
                it.dateModifiedEpochMillis == fresh.dateModifiedEpochMillis
        } == true
        val trashState = MediaStoreTrashStateResolver.resolve(
            existingAuraTrashed = existing?.isAuraTrashed ?: false,
            existingSystemTrashed = existing?.isSystemTrashed,
            existingTrashedAtEpochMillis = existing?.trashedAtEpochMillis ?: 0L,
            freshSystemTrashed = fresh.isSystemTrashed,
            nowEpochMillis = nowEpochMillis,
        )
        return fresh.copy(
            id = existing?.id ?: 0L,
            isFavorite = existing?.isFavorite ?: false,
            isAvailable = true,
            isTrashed = trashState.isTrashed,
            isAuraTrashed = trashState.isAuraTrashed,
            isSystemTrashed = trashState.isSystemTrashed,
            trashedAtEpochMillis = trashState.trashedAtEpochMillis,
            sha256Hash = existing?.takeIf { contentUnchanged }?.sha256Hash,
            perceptualHash = existing?.takeIf { contentUnchanged }?.perceptualHash,
        )
    }

    fun countNew(
        freshItems: List<MediaItemEntity>,
        existingByUri: Map<String, MediaItemEntity>,
    ): Int = freshItems.count { it.contentUri !in existingByUri }
}
