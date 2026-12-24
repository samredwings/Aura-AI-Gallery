package ai.sakana.aura.gallery.domain.agent

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Typed result contracts. JSON serialization happens only when crossing back into LiteRT-LM. */
sealed interface AgentToolResult {
    val tool: String
}

data class AgentActionSuccess(
    override val tool: String,
    val message: String,
) : AgentToolResult

data class AgentMediaMatch(
    val mediaRef: String,
    val name: String,
    val type: String,
    val folder: String,
    val capturedAtEpochMillis: Long,
)

data class AgentMediaSearchSuccess(
    val count: Long,
    val items: List<AgentMediaMatch>,
) : AgentToolResult {
    override val tool: String = "search_media"
}

data class AgentContinuationMedia(
    val mediaRef: String,
    val name: String,
)

data class AgentContinuationSuggestion(
    val groupIndex: Long,
    val count: Long,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val media: List<AgentContinuationMedia>,
)

data class AgentContinuationSearchSuccess(
    val suggestions: List<AgentContinuationSuggestion>,
) : AgentToolResult {
    override val tool: String = "find_continuation_shots"
}

data class AgentActionFailure(
    override val tool: String,
    val message: String,
) : AgentToolResult

/**
 * Parses structured handler payloads into typed values and serializes those values into the
 * established wire envelope. Legacy and native model response paths consume the same JSON.
 */
object AgentToolResultCodec {
    fun success(tool: String, handlerPayload: String): AgentToolResult {
        return when (tool) {
            "search_media" -> {
                val payload = JsonParser.parseString(handlerPayload).asJsonObject
                require(payload.get("ok")?.asBoolean == true) { "Search result must declare success." }
                val items = payload.getAsJsonArray("items").map { element ->
                    val item = element.asJsonObject
                    AgentMediaMatch(
                        mediaRef = item.get("media_ref").asString,
                        name = item.get("name").asString,
                        type = item.get("type").asString,
                        folder = item.get("folder").asString,
                        capturedAtEpochMillis = item.get("captured_at").asLong,
                    )
                }
                AgentMediaSearchSuccess(payload.get("count").asLong, items)
            }
            "find_continuation_shots" -> {
                val payload = JsonParser.parseString(handlerPayload).asJsonObject
                require(payload.get("ok")?.asBoolean == true) { "Continuation result must declare success." }
                val suggestions = payload.getAsJsonArray("suggestions").map { element ->
                    val group = element.asJsonObject
                    val media = group.getAsJsonArray("media").map { mediaElement ->
                        val item = mediaElement.asJsonObject
                        AgentContinuationMedia(item.get("media_ref").asString, item.get("name").asString)
                    }
                    AgentContinuationSuggestion(
                        groupIndex = group.get("group_index").asLong,
                        count = group.get("count").asLong,
                        startEpochMillis = group.get("start_time").asLong,
                        endEpochMillis = group.get("end_time").asLong,
                        media = media,
                    )
                }
                AgentContinuationSearchSuccess(suggestions)
            }
            else -> AgentActionSuccess(tool, handlerPayload)
        }
    }

    fun encode(result: AgentToolResult): String = when (result) {
        is AgentActionSuccess -> JsonObject().apply {
            addProperty("ok", true)
            addProperty("result", result.message)
        }.toString()
        is AgentMediaSearchSuccess -> JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", result.count)
            add("items", JsonArray().apply {
                result.items.forEach { item ->
                    add(JsonObject().apply {
                        addProperty("media_ref", item.mediaRef)
                        addProperty("name", item.name)
                        addProperty("type", item.type)
                        addProperty("folder", item.folder)
                        addProperty("captured_at", item.capturedAtEpochMillis)
                    })
                }
            })
        }.toString()
        is AgentContinuationSearchSuccess -> JsonObject().apply {
            addProperty("ok", true)
            add("suggestions", JsonArray().apply {
                result.suggestions.forEach { suggestion ->
                    add(JsonObject().apply {
                        addProperty("group_index", suggestion.groupIndex)
                        addProperty("count", suggestion.count)
                        addProperty("start_time", suggestion.startEpochMillis)
                        addProperty("end_time", suggestion.endEpochMillis)
                        add("media", JsonArray().apply {
                            suggestion.media.forEach { media ->
                                add(JsonObject().apply {
                                    addProperty("media_ref", media.mediaRef)
                                    addProperty("name", media.name)
                                })
                            }
                        })
                    })
                }
            })
        }.toString()
        is AgentActionFailure -> JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", result.message.take(500))
        }.toString()
    }
}
