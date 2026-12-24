package ai.sakana.aura.gallery.data.agent

/** Pure, JVM-testable description of one reviewable Aura tool. */
internal data class AgentToolDefinition(
    val name: String,
    val description: String,
    val properties: String = "{}",
    val required: List<String> = emptyList(),
) {
    fun toOpenApiJsonString(): String = buildString {
        append("{\"name\":\"").append(name)
        append("\",\"description\":\"").append(description.replace("\"", "\\\""))
        append("\",\"parameters\":{\"type\":\"object\",\"properties\":")
        append(properties)
        if (required.isNotEmpty()) {
            append(",\"required\":[")
            append(required.joinToString(",") { "\"$it\"" })
            append(']')
        }
        append("}}")
    }

    fun approvalRequiredResult(): String =
        "{\"ok\":false,\"error\":\"Aura actions require explicit approval in the app.\"}"
}

internal object AuraAgentToolDefinitions {
    val all = listOf(
        AgentToolDefinition("navigate", "Open a supported Aura gallery destination.", """{"screen":{"type":"string","enum":["photos","library","gallery","favorites","favourites","videos","albums","people","ai_sets","sets","explore","optimize","duplicates","settings","recently_deleted","trash","recycle_bin","agent"]}}""", listOf("screen")),
        AgentToolDefinition("search_media", "Find accessible photos or videos by file name, folder, path or MIME type. Results include opaque media_ref tokens, never file URIs.", """{"query":{"type":"string"},"media_type":{"type":"string","enum":["photo","video","all"]}}""", listOf("query")),
        AgentToolDefinition("open_latest_media", "Open an exact accessible search result using its opaque media_ref, or the newest accessible photo or video matching a query.", """{"media_type":{"type":"string","enum":["photo","video"]},"query":{"type":"string"},"media_ref":{"type":"string"}}"""),
        AgentToolDefinition("refresh_library", "Refresh Aura's on-device media index."),
        AgentToolDefinition("analyze_library", "Start on-device face and scene analysis for accessible media.", """{"destination":{"type":"string","enum":["people","ai_sets","sets"]}}""", listOf("destination")),
        AgentToolDefinition("scan_duplicates", "Open Optimize and scan accessible media for exact or similar duplicates.", """{"mode":{"type":"string","enum":["exact","similar"]}}"""),
        AgentToolDefinition("open_ai_erase", "Open an exact accessible photo by opaque media_ref, or find a matching photo, in the non-destructive AI Erase editor.", """{"query":{"type":"string"},"operation":{"type":"string"},"media_ref":{"type":"string"}}"""),
        AgentToolDefinition("open_tone_editor", "Open an exact accessible photo by opaque media_ref, or find a matching photo, in Aura's non-destructive tone editor.", """{"query":{"type":"string"},"media_ref":{"type":"string"}}"""),
        AgentToolDefinition("open_video_editor", "Open an exact accessible video by opaque media_ref, or find a matching video, in Aura's non-destructive Video Studio. This does not upload, edit or save anything until the user applies an edit.", """{"query":{"type":"string"},"media_ref":{"type":"string"}}"""),
        AgentToolDefinition("find_continuation_shots", "Find related photo sequences in the accessible library."),
        AgentToolDefinition("save_continuation_set", "Save a previously displayed continuation group after explicit user intent.", """{"group_index":{"type":"integer","minimum":0},"name":{"type":"string","maxLength":80}}""", listOf("group_index")),
        AgentToolDefinition("move_media_to_trash", "Request a recoverable Recently Deleted review for matching media or one exact opaque media_ref; never permanently delete.", """{"query":{"type":"string"},"media_ref":{"type":"string"}}"""),
        AgentToolDefinition("restore_from_trash", "Restore matching media from Aura's Recently Deleted collection.", """{"query":{"type":"string"}}""", listOf("query")),
        AgentToolDefinition("open_settings", "Open Aura Settings."),
        AgentToolDefinition("search_web", "Prepare a web search that still requires a separate user confirmation.", """{"query":{"type":"string","maxLength":180}}""", listOf("query")),
    )
}
