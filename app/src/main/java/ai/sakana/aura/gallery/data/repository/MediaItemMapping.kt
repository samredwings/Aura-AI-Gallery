package ai.sakana.aura.gallery.data.repository

import ai.sakana.aura.gallery.data.local.MediaItemEntity
import ai.sakana.aura.gallery.domain.model.MediaItem

/** Explicit persistence-to-domain mapping, kept pure for complete metadata regression tests. */
internal fun MediaItemEntity.toDomainMediaItem() = MediaItem(
    id = id,
    contentUri = contentUri,
    displayName = displayName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    dateTakenEpochMillis = dateTakenEpochMillis,
    width = width,
    height = height,
    isFavorite = isFavorite,
    mediaType = mediaType,
    bucketName = bucketName,
    relativePath = relativePath,
    durationMillis = durationMillis,
    isTrashed = isTrashed,
    isAuraTrashed = isAuraTrashed,
    isSystemTrashed = isSystemTrashed,
    trashedAtEpochMillis = trashedAtEpochMillis,
    dateModifiedEpochMillis = dateModifiedEpochMillis,
    sourceType = sourceType,
)
