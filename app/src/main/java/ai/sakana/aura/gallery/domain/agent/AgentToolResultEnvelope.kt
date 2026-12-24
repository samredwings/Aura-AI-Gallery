package ai.sakana.aura.gallery.domain.agent

/**
 * Compatibility façade for the established LiteRT-LM wire envelope.
 *
 * Internal Kotlin code now parses every successful action into an AgentToolResult subtype before
 * serialization. The legacy String helpers remain for tests/callers while the dispatcher uses the
 * typed entry points.
 */
object AgentToolResultEnvelope {
    fun parseSuccess(tool: String, value: String): AgentToolResult =
        AgentToolResultCodec.success(tool, value)

    fun encode(result: AgentToolResult): String = AgentToolResultCodec.encode(result)

    fun success(tool: String, value: String): String =
        encode(parseSuccess(tool, value))

    fun failure(tool: String, message: String): String =
        encode(AgentActionFailure(tool, message))

    /** Compatibility for legacy callers that do not have the tool name available. */
    fun failure(message: String): String =
        encode(AgentActionFailure("unknown", message))
}
