package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.domain.agent.AgentMediaSearch
import ai.sakana.aura.gallery.domain.agent.AgentMediaReferenceStore
import ai.sakana.aura.gallery.domain.agent.AgentToolRequest
import ai.sakana.aura.gallery.domain.agent.AgentToolResultSanitizer
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import com.google.gson.JsonArray
import com.google.gson.JsonObject

/** Deterministic Kotlin specialist; it can execute only its validated allowlisted request. */
internal class AgentMediaDiscoverySpecialist {
    suspend fun execute(request: AgentToolRequest, context: AgentActionDispatchContext): String {
        val callbacks = context.callbacks
        return when (request) {
        is AgentToolRequest.Navigate -> callbacks.requestNavigation(request.screen)
        is AgentToolRequest.SearchMedia -> {
        val mediaType = when (request.mediaType) {
        ai.sakana.aura.gallery.domain.agent.MediaQueryType.PHOTO -> "photo"
        ai.sakana.aura.gallery.domain.agent.MediaQueryType.VIDEO -> "video"
        ai.sakana.aura.gallery.domain.agent.MediaQueryType.ALL -> "all"
        }
        val matches = AgentMediaSearch.matchingMedia(
        request.query,
        mediaType,
        context.visibleItems,
        ).sortedByDescending(MediaItem::dateTakenEpochMillis).take(AgentToolResultSanitizer.MAX_MEDIA_ITEMS)
        val array = JsonArray()
        matches.forEach { item ->
        array.add(JsonObject().apply {
        addProperty("media_ref", AgentMediaReferenceStore.issue(item.contentUri))
        addProperty("name", item.displayName ?: "Untitled")
        addProperty("type", if (item.isVideo) "video" else "photo")
        addProperty("folder", item.bucketName)
        addProperty("captured_at", item.dateTakenEpochMillis)
        })
        }
        JsonObject().apply {
        addProperty("ok", true)
        addProperty("count", matches.size)
        add("items", array)
        }.toString()
        }
        is AgentToolRequest.OpenLatestMedia -> {
        val referenced = request.mediaRef?.let { mediaRef ->
        AgentMediaReferenceStore.resolve(mediaRef, context.latestVisibleItems)
        ?: error("That media reference expired or the item is no longer accessible. Search the gallery again.")
        }
        if (referenced != null && request.mediaType != null) {
        val requestedVideo = request.mediaType == ai.sakana.aura.gallery.domain.agent.LatestMediaType.VIDEO
        check(referenced.isVideo == requestedVideo) { "The media reference does not match the requested media type." }
        }
        val mediaType = when (request.mediaType) {
        ai.sakana.aura.gallery.domain.agent.LatestMediaType.VIDEO -> "video"
        else -> "photo"
        }
        val query = request.query
        val namedMatches = when {
        referenced != null -> emptyList()
        query.isBlank() -> context.visibleItems.filter { item ->
        if (mediaType == "video") item.isVideo else !item.isVideo
        }
        else -> AgentMediaSearch.matchingMedia(query, mediaType, context.visibleItems)
        }
        val matches = when {
        referenced != null -> listOf(referenced)
        namedMatches.isNotEmpty() -> namedMatches
        mediaType == "photo" && AgentMediaSearch.requestsMultiplePeople(query) ->
        AgentMediaSearch.matchingPhotosWithAtLeastFaces(context.visibleItems, context.detectedFaces)
        else -> emptyList()
        }
        val latest = if (referenced != null) referenced else matches.maxByOrNull(MediaItem::dateTakenEpochMillis)
        if (latest == null) {
        if (query.isBlank()) error("No matching media is available on this device.")
        else if (mediaType == "photo" && AgentMediaSearch.requestsMultiplePeople(query) && context.detectedFaces.isEmpty()) {
        error("No local face samples are indexed yet. Run 'recognize faces' first, then ask Aura to open a photo with two or more detected faces.")
        } else if (mediaType == "photo" && AgentMediaSearch.requestsMultiplePeople(query)) {
        error("No accessible photo with at least two detected faces was found. No image was opened.")
        } else {
        error("No accessible $mediaType matches '$query' in your photo names, albums or folders. Nothing was opened.")
        }
        }
        callbacks.openLatestMedia(latest)
        "Opened ${latest.displayName ?: if (latest.isVideo) "latest video" else "latest photo"}."
        }
        
        AgentToolRequest.RefreshLibrary -> {
        if (context.access == MediaAccessLevel.DENIED) error("Grant Aura media access before refreshing the device library.")
        callbacks.refreshLibrary()
        "Started a local refresh of your device media index."
        }
            else -> error("The Media Discovery specialist received an unsupported request.")
        }
    }
}
