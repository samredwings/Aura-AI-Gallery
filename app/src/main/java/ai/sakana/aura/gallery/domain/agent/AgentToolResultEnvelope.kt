package ai.sakana.aura.gallery.domain.agent

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Creates the result envelope consumed by AgentToolResultSanitizer.
 *
 * Search and continuation tools already produce structured JSON. Keeping those payloads as
 * objects is essential: nesting them inside a string would bypass the sanitizer's per-item
 * validation and hide the arrays from the local model.
 */
object AgentToolResultEnvelope {
    private val structuredPayloadKeys = mapOf(
        "search_media" to "items",
        "find_continuation_shots" to "suggestions",
    )

    fun success(tool: String, value: String): String {
        val payloadKey = structuredPayloadKeys[tool]
            ?: return JsonObject().apply {
                addProperty("ok", true)
                addProperty("result", value)
            }.toString()

        val parsed = JsonParser.parseString(value)
        require(parsed.isJsonObject) { "Structured tool result must be a JSON object." }
        val payload = parsed.asJsonObject
        val ok = payload.get("ok")
        require(
            ok != null && ok.isJsonPrimitive && ok.asJsonPrimitive.isBoolean && ok.asBoolean,
        ) { "Structured tool result must declare success." }
        require(payload.has(payloadKey)) {
            "Structured tool result is missing its '$payloadKey' payload."
        }
        return payload.toString()
    }

    fun failure(message: String): String = JsonObject().apply {
        addProperty("ok", false)
        addProperty("error", message.take(500))
    }.toString()
}
