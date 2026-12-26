package ai.sakana.aura.gallery.domain.agent

/** Typed, validated requests created from persisted/native string arguments before dispatch. */
sealed interface AgentToolRequest {
    val tool: String

    data class Navigate(val screen: String) : AgentToolRequest { override val tool = "navigate" }
    data class SearchMedia(val query: String, val mediaType: MediaQueryType) : AgentToolRequest { override val tool = "search_media" }
    data class OpenLatestMedia(val mediaType: LatestMediaType?, val query: String, val mediaRef: String?) : AgentToolRequest { override val tool = "open_latest_media" }
    data object RefreshLibrary : AgentToolRequest { override val tool = "refresh_library" }
    data class AnalyzeLibrary(val destination: String) : AgentToolRequest { override val tool = "analyze_library" }
    data class ScanDuplicates(val mode: DuplicateMode) : AgentToolRequest { override val tool = "scan_duplicates" }
    data class OpenAiErase(val query: String, val operation: String, val mediaRef: String?, val regionPrompt: String = "") : AgentToolRequest { override val tool = "open_ai_erase" }
    data class OpenToneEditor(val query: String, val mediaRef: String?) : AgentToolRequest { override val tool = "open_tone_editor" }
    data class OpenVideoEditor(val query: String, val mediaRef: String?) : AgentToolRequest { override val tool = "open_video_editor" }
    data object FindContinuationShots : AgentToolRequest { override val tool = "find_continuation_shots" }
    data class SaveContinuationSet(val groupIndex: Int, val name: String?) : AgentToolRequest { override val tool = "save_continuation_set" }
    data class MoveMediaToTrash(val query: String, val mediaRef: String?) : AgentToolRequest { override val tool = "move_media_to_trash" }
    data class RestoreFromTrash(val query: String) : AgentToolRequest { override val tool = "restore_from_trash" }
    data object OpenSettings : AgentToolRequest { override val tool = "open_settings" }
    data class SearchWeb(val query: String) : AgentToolRequest { override val tool = "search_web" }
}

enum class MediaQueryType { PHOTO, VIDEO, ALL }
enum class LatestMediaType { PHOTO, VIDEO }
enum class DuplicateMode(val wireValue: String) { EXACT("exact"), SIMILAR("similar") }

object AgentToolRequestParser {
    fun parse(tool: String, arguments: Map<String, String>): AgentToolRequest? {
        if (AgentToolArgumentPolicy.validationError(tool, arguments) != null) return null
        return when (tool) {
            "navigate" -> AgentToolRequest.Navigate(arguments.getValue("screen").trim().lowercase())
            "search_media" -> AgentToolRequest.SearchMedia(
                query = arguments.getValue("query"),
                mediaType = when (arguments["media_type"]?.lowercase()) {
                    "photo" -> MediaQueryType.PHOTO
                    "video" -> MediaQueryType.VIDEO
                    else -> MediaQueryType.ALL
                },
            )
            "open_latest_media" -> AgentToolRequest.OpenLatestMedia(
                mediaType = when (arguments["media_type"]) {
                    "video" -> LatestMediaType.VIDEO
                    "photo" -> LatestMediaType.PHOTO
                    else -> null
                },
                query = arguments["query"].orEmpty(),
                mediaRef = arguments["media_ref"],
            )
            "refresh_library" -> AgentToolRequest.RefreshLibrary
            "analyze_library" -> AgentToolRequest.AnalyzeLibrary(arguments.getValue("destination"))
            "scan_duplicates" -> AgentToolRequest.ScanDuplicates(
                if (arguments["mode"] == "similar") DuplicateMode.SIMILAR else DuplicateMode.EXACT,
            )
            "open_ai_erase" -> AgentToolRequest.OpenAiErase(
                arguments["query"].orEmpty(),
                arguments["operation"].orEmpty(),
                arguments["media_ref"],
                ClipSegRequestPolicy.normalizeRegionPrompt(arguments["region_prompt"].orEmpty()).orEmpty(),
            )
            "open_tone_editor" -> AgentToolRequest.OpenToneEditor(arguments["query"].orEmpty(), arguments["media_ref"])
            "open_video_editor" -> AgentToolRequest.OpenVideoEditor(arguments["query"].orEmpty(), arguments["media_ref"])
            "find_continuation_shots" -> AgentToolRequest.FindContinuationShots
            "save_continuation_set" -> AgentToolRequest.SaveContinuationSet(
                groupIndex = arguments.getValue("group_index").toInt(),
                name = arguments["name"]?.takeIf(String::isNotBlank),
            )
            "move_media_to_trash" -> AgentToolRequest.MoveMediaToTrash(arguments["query"].orEmpty(), arguments["media_ref"])
            "restore_from_trash" -> AgentToolRequest.RestoreFromTrash(arguments.getValue("query"))
            "open_settings" -> AgentToolRequest.OpenSettings
            "search_web" -> AgentToolRequest.SearchWeb(arguments.getValue("query"))
            else -> null
        }
    }
}
