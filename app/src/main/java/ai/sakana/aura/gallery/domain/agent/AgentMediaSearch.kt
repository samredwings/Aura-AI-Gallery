package ai.sakana.aura.gallery.domain.agent

import ai.sakana.aura.gallery.domain.model.MediaItem
import java.util.Locale

/**
 * Deterministic, local-only media search for allowlisted Aura Agent actions.
 *
 * Searches only the caller-supplied, permission-filtered source list. It never queries MediaStore
 * itself and cannot expand the agent's access beyond the media already visible to the user.
 */
object AgentMediaSearch {
    private val broadQueries = setOf(
        "",
        "all",
        "everything",
        "latest",
        "latest photo",
        "latest video",
    )

    fun matchingMedia(
        query: String,
        mediaType: String,
        source: List<MediaItem>,
    ): List<MediaItem> {
        val terms = query.trim().lowercase(Locale.ROOT)
        val typed = source.filter { item ->
            when (mediaType.lowercase(Locale.ROOT)) {
                "photo", "photos", "image", "images" -> !item.isVideo
                "video", "videos" -> item.isVideo
                else -> true
            }
        }
        if (terms in broadQueries) return typed

        return typed.filter { item ->
            item.displayName.orEmpty().contains(terms, ignoreCase = true) ||
                item.bucketName.contains(terms, ignoreCase = true) ||
                item.relativePath.contains(terms, ignoreCase = true) ||
                item.mimeType.orEmpty().contains(terms, ignoreCase = true)
        }
    }
}
