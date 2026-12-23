package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.data.local.MediaVersionEntity

/** Keeps each edited lineage to one gallery tile while retaining every derivative in history. */
internal object MediaVersionGalleryPolicy {
    fun visibleContentUris(
        availableContentUris: Collection<String>,
        versions: List<MediaVersionEntity>,
    ): Set<String> {
        val available = availableContentUris.toSet()
        if (available.isEmpty() || versions.isEmpty()) return available

        val sourceByVersion = versions.associate { it.versionContentUri to it.sourceContentUri }
        val recordsByRoot = versions.mapNotNull { record ->
            rootOf(record.sourceContentUri, sourceByVersion)?.let { root -> root to record }
        }.groupBy({ it.first }, { it.second })
        val hidden = mutableSetOf<String>()

        recordsByRoot.forEach { (_, records) ->
            val latest = records.asSequence()
                .filter { it.versionContentUri in available }
                .maxWithOrNull(compareBy<MediaVersionEntity> { it.createdAtEpochMillis }.thenBy { it.id })
                ?: return@forEach
            records.forEach { record ->
                if (record.sourceContentUri != latest.versionContentUri) hidden += record.sourceContentUri
                if (record.versionContentUri != latest.versionContentUri) hidden += record.versionContentUri
            }
        }
        return available - hidden
    }

    fun historyFor(contentUri: String, versions: List<MediaVersionEntity>): List<MediaVersionEntity> {
        if (versions.isEmpty()) return emptyList()
        val sourceByVersion = versions.associate { it.versionContentUri to it.sourceContentUri }
        val root = rootOf(contentUri, sourceByVersion)
            ?: return versions.filter { it.sourceContentUri == contentUri || it.versionContentUri == contentUri }
        val lineage = versions
            .filter { rootOf(it.sourceContentUri, sourceByVersion) == root }
            .distinctBy(MediaVersionEntity::versionContentUri)
        val original = MediaVersionEntity(
            sourceContentUri = root,
            versionContentUri = root,
            operation = "ORIGINAL",
            prompt = "",
            modelId = "original-source",
            createdAtEpochMillis = 0L,
        )
        return (lineage + original)
            .sortedWith(compareByDescending<MediaVersionEntity> { it.createdAtEpochMillis }.thenByDescending { it.id })
    }

    private fun rootOf(uri: String, sourceByVersion: Map<String, String>): String? {
        var current = uri
        val visited = mutableSetOf<String>()
        while (visited.add(current)) {
            current = sourceByVersion[current] ?: return current
        }
        // Malformed cyclic metadata is excluded from collapsing rather than hiding media.
        return null
    }
}

internal object GalleryDestinationNavigation {
    fun backTarget(
        destination: Destination,
        agentReturnDestination: Destination = Destination.PHOTOS,
        settingsReturnDestination: Destination = Destination.EXPLORE,
    ): Destination? = when (destination) {
        Destination.PHOTOS -> null
        Destination.ALBUMS, Destination.EXPLORE -> Destination.PHOTOS
        Destination.AGENT -> agentReturnDestination.takeUnless { it == Destination.AGENT } ?: Destination.PHOTOS
        Destination.SETTINGS -> settingsReturnDestination.takeUnless { it == Destination.SETTINGS } ?: Destination.EXPLORE
        Destination.PEOPLE, Destination.AI_SETS, Destination.GENERATION, Destination.IMAGE_STUDIO, Destination.OPTIMIZE -> Destination.EXPLORE
    }
}

internal object AgentMediaContextPolicy {
    const val CURRENT_PHOTO_QUERY = "__AURA_CURRENT_OPEN_PHOTO__"

    fun isCurrentPhotoReference(query: String): Boolean {
        val normalized = query.trim().lowercase().replace(Regex("\\s+"), " ")
        return normalized.isBlank() || normalized == CURRENT_PHOTO_QUERY.lowercase() || normalized in setOf(
            "this", "this one", "this photo", "this image", "this picture", "the photo", "the image",
            "the picture", "current", "current photo", "current image", "open photo", "open image",
            "opened photo", "opened image", "currently open photo", "currently open image",
            "the currently open photo", "the currently open image", "the open photo", "the open image",
            "latest", "latest photo", "latest image", "the latest photo", "the latest image",
            "last photo", "last image", "photo", "image", "picture",
            "selected photo", "selected image", "the selected photo", "the selected image",
            "the photo that's open", "the image that's open", "the photo i opened", "the image i opened",
        )
    }

    fun promptWithCurrentPhoto(prompt: String, displayName: String?, width: Int, height: Int): String = buildString {
        appendLine("[Aura has the current photo open already: ${displayName?.take(120)?.ifBlank { "Untitled" } ?: "Untitled"}, ${width.coerceAtLeast(0)} × ${height.coerceAtLeast(0)} pixels. This is the image the user means by 'this photo' or 'this image'. For open_ai_erase or open_tone_editor use query '$CURRENT_PHOTO_QUERY'. Do not ask for a directory or file path. These tools only open the editor; never claim the pixels were edited or saved until Aura confirms the save.]")
        append("User request: ")
        append(prompt)
    }
}
