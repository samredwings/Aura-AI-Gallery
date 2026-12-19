package ai.sakana.aura.gallery.data.repository

/** Merges Aura's private recovery flag with the provider-owned Android MediaStore trash flag. */
internal object MediaStoreTrashStateResolver {
    data class State(
        val isAuraTrashed: Boolean,
        val isSystemTrashed: Boolean?,
        val isTrashed: Boolean,
        val trashedAtEpochMillis: Long,
    )

    fun resolve(
        existingAuraTrashed: Boolean,
        existingSystemTrashed: Boolean?,
        existingTrashedAtEpochMillis: Long,
        freshSystemTrashed: Boolean?,
        nowEpochMillis: Long,
    ): State {
        val systemTrashed = freshSystemTrashed ?: existingSystemTrashed
        val trashed = existingAuraTrashed || systemTrashed == true
        val trashedAt = if (trashed) {
            existingTrashedAtEpochMillis.takeIf { it > 0L } ?: nowEpochMillis.coerceAtLeast(0L)
        } else {
            0L
        }
        return State(
            isAuraTrashed = existingAuraTrashed,
            isSystemTrashed = systemTrashed,
            isTrashed = trashed,
            trashedAtEpochMillis = trashedAt,
        )
    }
}
