package ai.sakana.aura.gallery.domain.agent

import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.domain.recognition.DetectedFace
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

    /** True only for explicit natural-language requests that imply at least two visible people. */
    fun requestsMultiplePeople(query: String): Boolean {
        val normalized = query.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        return normalized in setOf(
            "couple", "a couple", "pair", "two people", "two persons",
            "group photo", "group of people", "family photo",
        )
    }

    /**
     * Returns permitted still photos with at least [minimumFaces] distinct detected faces.
     * The count is only a visual candidate signal; it does not imply relationship or identity.
     */
    fun matchingPhotosWithAtLeastFaces(
        source: List<MediaItem>,
        faces: List<DetectedFace>,
        minimumFaces: Int = 2,
    ): List<MediaItem> {
        require(minimumFaces >= 1) { "At least one face must be requested." }
        val permittedPhotos = source.filterNot(MediaItem::isVideo)
        if (permittedPhotos.isEmpty()) return emptyList()
        val permittedUris = permittedPhotos.mapTo(mutableSetOf(), MediaItem::contentUri)
        val faceCounts = faces.asSequence()
            .filter { it.contentUri in permittedUris }
            .groupBy(DetectedFace::contentUri)
            .mapValues { (_, samples) -> samples.distinctBy(DetectedFace::faceIndex).size }
        return permittedPhotos.filter { item -> (faceCounts[item.contentUri] ?: 0) >= minimumFaces }
    }

}
