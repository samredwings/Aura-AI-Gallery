package ai.sakana.aura.gallery.domain.agent

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Converts app-produced tool responses into a small, strict JSON contract before returning them
 * to the local model. Unknown keys and malformed payloads are replaced with a generic error.
 *
 * Media names and folder labels remain data: the caller must explicitly tell the model not to
 * treat any tool-result field as an instruction.
 */
object AgentToolResultSanitizer {
    const val MAX_SERIALIZED_CHARS = 4_000
    private const val MAX_RESULT_TEXT_CHARS = 1_200
    private const val MAX_ERROR_TEXT_CHARS = 500
    const val MAX_MEDIA_ITEMS = 16
    const val MAX_SUGGESTION_GROUPS = 6
    const val MAX_GROUP_MEDIA_ITEMS = 6
    private const val MAX_MEDIA_REF_CHARS = 37
    private const val MAX_NAME_CHARS = 240
    private const val MAX_FOLDER_CHARS = 160

    private val resultKeys = setOf("ok", "result", "error", "count", "items", "suggestions")
    private val mediaItemKeys = setOf("media_ref", "name", "type", "folder", "captured_at")
    private val suggestionKeys = setOf("group_index", "count", "start_time", "end_time", "media")
    private val suggestionMediaKeys = setOf("media_ref", "name")

    /** Returns one validated result object for LiteRT-LM's native ToolResponse content. */
    fun sanitizeForNativeToolResponse(tool: String, rawResult: String): String {
        val entries = JsonParser.parseString(serialize(listOf(tool to rawResult))).asJsonArray
        return entries.single().asJsonObject.getAsJsonObject("result").toString()
    }

    fun serialize(results: List<Pair<String, String>>): String {
        val entries = JsonArray()
        results.take(AgentResponseParser.MAX_ACTIONS).forEach { (tool, rawResult) ->
            if (!AgentResponseParser.isAllowedTool(tool)) return@forEach

            val safeResult = runCatching { sanitize(tool, rawResult) }
                .getOrElse { invalidResult() }
            entries.add(JsonObject().apply {
                addProperty("tool", tool)
                add("result", safeResult)
            })
        }

        val json = entries.toString()
        return if (json.length <= MAX_SERIALIZED_CHARS) {
            json
        } else {
            JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("tool", "tool_result")
                    add("result", invalidResult("Tool results exceeded the safe context limit. Narrow the search and try again."))
                })
            }.toString()
        }
    }

    private fun sanitize(tool: String, raw: String): JsonObject {
        val source = JsonParser.parseString(raw)
        require(source.isJsonObject) { "Tool result must be a JSON object." }
        val input = source.asJsonObject
        require(input.entrySet().all { it.key in resultKeys }) { "Unexpected tool-result field." }

        val okValue = input.get("ok")
        require(okValue != null && okValue.isJsonPrimitive && okValue.asJsonPrimitive.isBoolean) {
            "Tool result status is missing."
        }
        val ok = okValue.asBoolean
        require(if (ok) !input.has("error") else input.has("error")) { "Tool result status does not match its payload." }

        val output = JsonObject().apply { addProperty("ok", ok) }
        if (input.has("result")) {
            require(ok) { "Failed tool results cannot contain a success result." }
            output.addProperty("result", boundedString(input.get("result"), MAX_RESULT_TEXT_CHARS))
        }
        if (input.has("error")) {
            require(!ok) { "Successful tool results cannot contain an error." }
            output.addProperty("error", boundedString(input.get("error"), MAX_ERROR_TEXT_CHARS))
        }
        if (input.has("count")) {
            output.addProperty("count", nonNegativeLong(input.get("count")))
        }
        if (input.has("items")) {
            require(tool == "search_media" && ok) { "Media items are not valid for this tool." }
            output.add("items", sanitizeMediaItems(input.get("items")))
        }
        if (input.has("suggestions")) {
            require(tool == "find_continuation_shots" && ok) { "Suggestions are not valid for this tool." }
            output.add("suggestions", sanitizeSuggestions(input.get("suggestions")))
        }

        require(
            if (ok) input.has("result") || input.has("items") || input.has("suggestions")
            else input.has("error"),
        ) { "Tool result has no content." }
        return output
    }

    private fun sanitizeMediaItems(value: JsonElement?): JsonArray {
        require(value != null && value.isJsonArray) { "Media items must be an array." }
        val source = value.asJsonArray
        require(source.size() <= MAX_MEDIA_ITEMS) { "Too many media items." }
        return JsonArray().apply {
            source.forEach { element ->
                require(element.isJsonObject) { "Media item must be an object." }
                val item = element.asJsonObject
                require(item.entrySet().all { it.key in mediaItemKeys }) { "Unexpected media-item field." }
                val mediaRef = boundedString(item.get("media_ref"), MAX_MEDIA_REF_CHARS)
                require(Regex("mref_[a-f0-9]{32}").matches(mediaRef)) { "Media reference is not an opaque Aura reference." }
                val type = boundedString(item.get("type"), 16)
                require(type == "photo" || type == "video") { "Unknown media type." }
                add(JsonObject().apply {
                    addProperty("media_ref", mediaRef)
                    addProperty("name", boundedString(item.get("name"), MAX_NAME_CHARS))
                    addProperty("type", type)
                    addProperty("folder", boundedString(item.get("folder"), MAX_FOLDER_CHARS))
                    addProperty("captured_at", nonNegativeLong(item.get("captured_at")))
                })
            }
        }
    }

    private fun sanitizeSuggestions(value: JsonElement?): JsonArray {
        require(value != null && value.isJsonArray) { "Suggestions must be an array." }
        val source = value.asJsonArray
        require(source.size() <= MAX_SUGGESTION_GROUPS) { "Too many suggestion groups." }
        return JsonArray().apply {
            source.forEach { element ->
                require(element.isJsonObject) { "Suggestion must be an object." }
                val group = element.asJsonObject
                require(group.entrySet().all { it.key in suggestionKeys }) { "Unexpected suggestion field." }
                val media = group.get("media")
                require(media != null && media.isJsonArray) { "Suggestion media must be an array." }
                require(media.asJsonArray.size() <= MAX_GROUP_MEDIA_ITEMS) { "Too many media items in a suggestion." }
                add(JsonObject().apply {
                    addProperty("group_index", nonNegativeLong(group.get("group_index")))
                    addProperty("count", nonNegativeLong(group.get("count")))
                    addProperty("start_time", nonNegativeLong(group.get("start_time")))
                    addProperty("end_time", nonNegativeLong(group.get("end_time")))
                    add("media", JsonArray().apply {
                        media.asJsonArray.forEach { mediaElement ->
                            require(mediaElement.isJsonObject) { "Suggestion media item must be an object." }
                            val item = mediaElement.asJsonObject
                            require(item.entrySet().all { it.key in suggestionMediaKeys }) {
                                "Unexpected suggestion media field."
                            }
                            val mediaRef = boundedString(item.get("media_ref"), MAX_MEDIA_REF_CHARS)
                            require(Regex("mref_[a-f0-9]{32}").matches(mediaRef)) { "Media reference is not an opaque Aura reference." }
                            add(JsonObject().apply {
                                addProperty("media_ref", mediaRef)
                                addProperty("name", boundedString(item.get("name"), MAX_NAME_CHARS))
                            })
                        }
                    })
                })
            }
        }
    }

    private fun boundedString(value: JsonElement?, maxChars: Int): String {
        require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isString) {
            "Expected a string field."
        }
        val text = value.asString
        require(text.length <= maxChars) { "A tool-result string exceeded its limit." }
        return text
    }

    private fun nonNegativeLong(value: JsonElement?): Long {
        require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isNumber) {
            "Expected a numeric field."
        }
        val encoded = value.asJsonPrimitive.toString()
        require(encoded.matches(Regex("(?:0|[1-9][0-9]*)"))) {
            "Numeric tool-result fields must be whole, non-negative integers."
        }
        return encoded.toLongOrNull()
            ?: error("Numeric tool-result field is outside the supported range.")
    }

    private fun invalidResult(
        message: String = "Aura could not validate this tool result. Unvalidated data was not sent to the model.",
    ) = JsonObject().apply {
        addProperty("ok", false)
        addProperty("error", message)
    }
}
