package ai.sakana.aura.gallery.domain.agent

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

/** Structured responses from the local LLM are parsed as data; no generated code is evaluated. */
data class AgentAction(val tool: String, val arguments: Map<String, String>)
data class AgentResponse(val message: String, val actions: List<AgentAction>)

data class AgentNativeToolCall(val name: String, val arguments: Map<String, Any?>)

object AgentResponseParser {
    private val allowedTools = setOf(
        "navigate", "search_media", "open_latest_media", "refresh_library", "analyze_library",
        "scan_duplicates", "open_ai_erase", "open_tone_editor", "open_video_editor", "find_continuation_shots", "save_continuation_set",
        "move_media_to_trash", "restore_from_trash", "open_settings", "search_web",
    )

    fun isAllowedTool(tool: String): Boolean = tool in allowedTools

    /** Returns false when any native call would be lost or altered by Aura's review contract. */
    fun canRepresentNativeToolCalls(toolCalls: List<AgentNativeToolCall>): Boolean =
        toolCalls.size <= MAX_ACTIONS && toolCalls.all { call ->
            isAllowedTool(call.name) && call.arguments.size <= MAX_ARGUMENTS &&
                call.arguments.all { (key, value) ->
                    key.length in 1..MAX_ARGUMENT_LENGTH &&
                        key.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*")) &&
                        nativeArgumentValue(call.name, key, value) != null
                } && AgentToolArgumentPolicy.validationError(
                    call.name,
                    call.arguments.mapValues { (key, value) -> requireNotNull(nativeArgumentValue(call.name, key, value)) },
                ) == null
        }

    /** Converts SDK-native calls only when every call and argument can be represented exactly. */
    fun withNativeToolCalls(response: AgentResponse, toolCalls: List<AgentNativeToolCall>): AgentResponse {
        if (toolCalls.isEmpty()) return response
        if (!canRepresentNativeToolCalls(toolCalls)) return response.copy(actions = emptyList())
        val nativeActions = toolCalls.map { call ->
            AgentAction(
                call.name,
                call.arguments.mapValues { (key, value) -> requireNotNull(nativeArgumentValue(call.name, key, value)) },
            )
        }
        return response.copy(actions = nativeActions)
    }

    private fun nativeArgumentValue(tool: String, key: String, value: Any?): String? {
        if (tool == "save_continuation_set" && key == "group_index") {
            return when (value) {
                is Byte, is Short, is Int, is Long -> value.toString()
                is JsonPrimitive -> value.takeIf { it.isNumber }?.toString()
                else -> null
            }?.takeIf { it.length <= MAX_VALUE_LENGTH }
        }
        return when (value) {
            is String -> value.takeIf { it.length <= MAX_VALUE_LENGTH }
            is JsonPrimitive -> value.takeIf { it.isString }?.asString?.takeIf { it.length <= MAX_VALUE_LENGTH }
            else -> null
        }
    }

    fun parse(raw: String): AgentResponse {
        val cleaned = raw.trim()
            .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return AgentResponse(AgentResponseTruthPolicy.normalize(cleaned.take(MAX_MESSAGE_LENGTH)), emptyList())
        return runCatching {
            val root = JsonParser.parseString(cleaned.substring(start, end + 1)).asJsonObject
            val originalMessage = root.get("message")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                ?.asString?.take(MAX_MESSAGE_LENGTH).orEmpty()
            val source = root.get("actions")?.takeIf { it.isJsonArray }?.asJsonArray
            val actions = mutableListOf<AgentAction>()
            var rejectedActions = (source?.size() ?: 0) - (source?.size() ?: 0).coerceAtMost(MAX_ACTIONS)
            source?.take(MAX_ACTIONS)?.forEach { element ->
                val action = if (element.isJsonObject) parseAction(element.asJsonObject) else null
                if (action == null) rejectedActions++ else actions += action
            }
            val message = if (rejectedActions > 0) {
                val warning = "I couldn't safely prepare $rejectedActions requested action(s), so nothing in those actions was run. Please rephrase or choose a supported option."
                val prefixLimit = (MAX_MESSAGE_LENGTH - warning.length - 2).coerceAtLeast(0)
                listOf(originalMessage.take(prefixLimit), warning)
                    .filter(String::isNotBlank)
                    .joinToString("\n\n")
            } else originalMessage
            AgentResponse(AgentResponseTruthPolicy.normalize(message), actions)
        }.getOrElse { AgentResponse(AgentResponseTruthPolicy.normalize(cleaned.take(MAX_MESSAGE_LENGTH)), emptyList()) }
    }

    private fun parseAction(item: JsonObject): AgentAction? {
        if (item.entrySet().any { it.key !in setOf("tool", "arguments") }) return null
        val toolValue = item.get("tool")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            ?: return null
        if (!isAllowedTool(toolValue)) return null

        val argumentElement = item.get("arguments")
        if (argumentElement != null && !argumentElement.isJsonObject) return null
        val sourceArguments = argumentElement?.asJsonObject
        if ((sourceArguments?.size() ?: 0) > MAX_ARGUMENTS) return null

        val values = LinkedHashMap<String, String>()
        sourceArguments?.entrySet()?.forEach { (key, value) ->
            if (key.length !in 1..MAX_ARGUMENT_LENGTH || !key.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*"))) return null
            if (!value.isJsonPrimitive) return null
            val primitive = value.asJsonPrimitive
            val encoded = when {
                primitive.isString -> primitive.asString
                toolValue == "save_continuation_set" && key == "group_index" && primitive.isNumber -> primitive.toString()
                else -> return null
            }
            if (encoded.length > MAX_VALUE_LENGTH) return null
            values[key] = encoded
        }
        if (AgentToolArgumentPolicy.validationError(toolValue, values) != null) return null
        return AgentAction(toolValue, values)
    }

    const val MAX_MESSAGE_LENGTH = 1_200
    const val MAX_ACTIONS = 4
    private const val MAX_ARGUMENTS = 8
    private const val MAX_ARGUMENT_LENGTH = 48
    private const val MAX_VALUE_LENGTH = 240
}
