package ai.sakana.aura.gallery.domain.agent

/**
 * Validates the argument shape for each existing Aura tool before it can become a reviewable
 * action. This is the common contract for legacy JSON actions and native LiteRT-LM tool calls.
 * It validates syntax and bounded values only; user-intent, permission and media-access checks
 * remain in their existing execution policies and handlers.
 */
object AgentToolArgumentPolicy {
    private const val MAX_ARGUMENTS = 8
    private const val MAX_TEXT_LENGTH = 240
    private const val MAX_ACTION_NAME_LENGTH = 80

    private val allowedArguments = mapOf(
        "navigate" to setOf("screen"),
        "search_media" to setOf("query", "media_type"),
        "open_latest_media" to setOf("media_type", "query"),
        "refresh_library" to emptySet(),
        "analyze_library" to setOf("destination"),
        "scan_duplicates" to setOf("mode"),
        "open_ai_erase" to setOf("query", "operation"),
        "open_tone_editor" to setOf("query"),
        "open_video_editor" to setOf("query"),
        "find_continuation_shots" to emptySet(),
        "save_continuation_set" to setOf("group_index", "name"),
        "move_media_to_trash" to setOf("query"),
        "restore_from_trash" to setOf("query"),
        "open_settings" to emptySet(),
        "search_web" to setOf("query"),
    )

    private val requiredArguments = mapOf(
        "navigate" to setOf("screen"),
        "search_media" to setOf("query"),
        "analyze_library" to setOf("destination"),
        "move_media_to_trash" to setOf("query"),
        "restore_from_trash" to setOf("query"),
        "search_web" to setOf("query"),
        "save_continuation_set" to setOf("group_index"),
    )

    private val supportedScreens = setOf(
        "photos", "library", "gallery", "favorites", "favourites", "videos",
        "albums", "explore", "people", "ai_sets", "sets", "optimize", "duplicates",
        "settings", "recently_deleted", "trash", "recycle_bin", "agent",
    )

    /** Returns a safe, user-independent validation reason, or null when the shape is valid. */
    fun validationError(tool: String, arguments: Map<String, String>): String? {
        if (tool !in allowedArguments) return "Unsupported tool."
        val allowed = allowedArguments[tool] ?: return "Unsupported tool."
        if (arguments.size > MAX_ARGUMENTS) return "Too many arguments."
        if (arguments.keys.any { it !in allowed }) return "Unexpected argument."
        if (arguments.keys.any { key -> key.isBlank() || key.length > 48 || !key.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*")) }) {
            return "Invalid argument name."
        }
        if (arguments.values.any { value ->
                value.length > MAX_TEXT_LENGTH || value.any { it.code < 0x20 }
            }) return "Argument value is too long or contains control characters."

        val missing = requiredArguments[tool].orEmpty().firstOrNull { arguments[it].isNullOrBlank() }
        if (missing != null) return "A required argument is missing."

        return when (tool) {
            "navigate" -> if (arguments.getValue("screen").trim().lowercase() in supportedScreens) null else "Unsupported destination."
            "search_media" -> enumError(arguments["media_type"], setOf("photo", "video", "all"))
            "open_latest_media" -> enumError(arguments["media_type"], setOf("photo", "video"))
            "analyze_library" -> enumError(arguments["destination"], setOf("people", "ai_sets", "sets"))
            "scan_duplicates" -> enumError(arguments["mode"], setOf("exact", "similar"))
            "save_continuation_set" -> {
                val index = arguments.getValue("group_index")
                when {
                    !index.matches(Regex("(?:0|[1-9][0-9]*)")) -> "The continuation group index must be a non-negative integer."
                    index.toIntOrNull() == null -> "The continuation group index is too large."
                    (arguments["name"]?.length ?: 0) > MAX_ACTION_NAME_LENGTH -> "The continuation name is too long."
                    else -> null
                }
            }
            "search_web" -> if (arguments.getValue("query").length > WebSearchPolicy.MAX_QUERY_LENGTH) {
                "The web search query is too long."
            } else null
            else -> null
        }
    }

    private fun enumError(value: String?, allowed: Set<String>): String? =
        if (value == null || value in allowed) null else "Unsupported argument value."
}
