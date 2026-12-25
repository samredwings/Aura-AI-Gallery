package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import ai.sakana.aura.gallery.platform.MediaPermissionPolicy

/**
 * LifecycleRegistry can send an observer a catch-up ON_RESUME immediately when it is attached
 * while the Activity is already resumed. The initial access effect owns that first scan; only
 * later, real resumes need to revalidate an unchanged media grant.
 */
internal object GalleryResumeRefreshPolicy {
    fun shouldRefreshAfterResume(
        skipInitialResume: Boolean,
        previousAccess: MediaAccessLevel,
        resumedAccess: MediaAccessLevel,
        lastRefreshCompletedAtMs: Long = 0L,
        nowMs: Long = 0L,
        isRefreshing: Boolean = false,
    ): Boolean = !skipInitialResume &&
        previousAccess == resumedAccess &&
        resumedAccess != MediaAccessLevel.DENIED &&
        GalleryResumeRefreshThrottlePolicy.shouldRefresh(
            lastCompletedAtMs = lastRefreshCompletedAtMs,
            nowMs = nowMs,
            isRefreshing = isRefreshing,
        )
}

/** A permission-filtered media list and its URI allow-list, computed together in one pass. */
internal data class GalleryMediaVisibilitySnapshot(
    val items: List<MediaItem>,
    val contentUris: Set<String>,
)

internal fun createGalleryMediaVisibilitySnapshot(
    items: List<MediaItem>,
    accessLevel: MediaAccessLevel,
    partialSnapshotReady: Boolean,
    grantedMediaTypes: Set<String>,
): GalleryMediaVisibilitySnapshot {
    val visibleItems = items.filter { item ->
        MediaPermissionPolicy.canDisplayMediaItem(
            sourceType = item.sourceType,
            mediaType = item.mediaType,
            accessLevel = accessLevel,
            partialSnapshotReady = partialSnapshotReady,
            grantedMediaTypes = grantedMediaTypes,
        )
    }
    return GalleryMediaVisibilitySnapshot(
        items = visibleItems,
        contentUris = visibleItems.mapTo(LinkedHashSet(visibleItems.size), MediaItem::contentUri),
    )
}
