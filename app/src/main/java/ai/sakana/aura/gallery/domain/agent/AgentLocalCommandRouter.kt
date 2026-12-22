package ai.sakana.aura.gallery.domain.agent

import java.util.Locale

/**
 * Handles explicit gallery-navigation and analysis requests deterministically.
 * Known bounded commands become reviewable actions instead of relying on free-form inference.
 */
internal object AgentLocalCommandRouter {
    private val settingsCommand = Regex(
        "^(?:please\\s+)?(?:open|show|go to|navigate to|take me to)(?: the)? settings(?: screen)?(?: now| please)?$",
    )
    private val latestMediaCommand = Regex(
        """^(?:please )?(?:open|show|view|display)(?: me)?(?: the)? (?:last|latest|newest|most recent) (photo|image|picture|video|clip)(?: (?:of|from|in) (.+?))?(?: please)?$""",
    )
    private val navigationCommand = Regex(
        """^(?:please )?(?:open|show|go to|navigate to|take me to)(?: the)? (photos?|gallery|library|albums?|people|ai sets?|sets|explore|settings)(?: please)?$""",
    )
    private val organizeLibraryCommand = Regex(
        """^(?:please )?(?:organize|organise|sort|browse|manage)(?: my| the)? (?:photos?|pictures?|picturea|gallery|library)(?: please)?$""",
    )
    private val analyzeLibraryCommand = Regex(
        """^(?:(?:please )?(?:(?:you )?start to |start |run )?)?(?:analyze|analyse|scan|recognize|recognise|find)(?: with)? (?:(?:my|the|whole|entire|all) )*(?:gallery|library|photos?|pictures?|faces?|people|similar shots|similar photos|scenes)(?: and (?:similar shots|similar photos|scenes))?(?: please)?$""",
    )

    fun resolve(userPrompt: String, hasCurrentVideo: Boolean = false): AgentAction? {
        val normalized = userPrompt.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normalized.isBlank()) return null
        val currentVideoEditCommands = setOf(
            "edit this video", "edit this clip", "edit the current video", "edit current video",
            "edit the selected video", "edit selected video", "edit the current clip", "edit current clip",
        )
        if (hasCurrentVideo && normalized in currentVideoEditCommands) {
            return AgentAction("open_video_editor", mapOf("query" to AgentVideoMediaContextPolicy.CURRENT_VIDEO_QUERY))
        }
        if (normalized in setOf(
                "open video studio", "open video editor", "launch video studio", "launch video editor",
                "edit latest video", "edit the latest video", "edit newest video", "edit the newest video",
                "edit last video", "edit the last video", "edit latest clip", "edit the latest clip",
            )
        ) return AgentAction("open_video_editor", mapOf("query" to ""))
        if (normalized == "settings" || settingsCommand.matches(normalized)) {
            return AgentAction(tool = "open_settings", arguments = emptyMap())
        }
        latestMediaCommand.matchEntire(normalized)?.let { match ->
            val mediaType = if (match.groupValues[1] in setOf("video", "clip")) "video" else "photo"
            val query = match.groupValues.getOrNull(2).orEmpty().removePrefix("the ").trim()
            return AgentAction("open_latest_media", buildMap {
                put("media_type", mediaType)
                if (query.isNotBlank()) put("query", query)
            })
        }
        if (organizeLibraryCommand.matches(normalized)) {
            return AgentAction("navigate", mapOf("screen" to "photos"))
        }
        if (analyzeLibraryCommand.matches(normalized)) {
            val destination = when {
                normalized.contains("faces") || normalized.contains("face") || normalized.contains("people") -> "people"
                normalized.contains("similar") || normalized.contains("scene") -> "ai_sets"
                else -> "people"
            }
            return AgentAction("analyze_library", mapOf("destination" to destination))
        }
        navigationCommand.matchEntire(normalized)?.let { match ->
            val screen = when (match.groupValues[1]) {
                "photo", "photos", "gallery", "library" -> "photos"
                "album", "albums" -> "albums"
                "ai set", "ai sets", "set", "sets" -> "ai_sets"
                else -> match.groupValues[1]
            }
            return AgentAction("navigate", mapOf("screen" to screen))
        }
        return null
    }
}
