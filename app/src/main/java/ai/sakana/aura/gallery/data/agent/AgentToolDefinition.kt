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
        AgentToolDefinition("navigate", "Open a supported Aura screen.", """{"screen":{"type":"string","enum":["photos","library","gallery","favorites","favourites","videos","albums","people","ai_sets","sets","explore","optimize","duplicates","settings","recently_deleted","trash","recycle_bin","agent"]}}""", listOf("screen")),
        AgentToolDefinition("search_media", "Search permitted media metadata; return opaque media_ref tokens, never file URIs.", """{"query":{"type":"string"},"media_type":{"type":"string","enum":["photo","video","all"]}}""", listOf("query")),
        AgentToolDefinition("open_latest_media", "Open the newest match or an exact opaque media_ref.", """{"media_type":{"type":"string","enum":["photo","video"]},"query":{"type":"string"},"media_ref":{"type":"string"}}"""),
        AgentToolDefinition("refresh_library", "Refresh the on-device media index."),
        AgentToolDefinition("analyze_library", "Analyze permitted media on-device.", """{"destination":{"type":"string","enum":["people","ai_sets","sets"]}}""", listOf("destination")),
        AgentToolDefinition("scan_duplicates", "Scan permitted media for exact or similar duplicates.", """{"mode":{"type":"string","enum":["exact","similar"]}}"""),
        AgentToolDefinition("open_ai_erase", "Open masked AI inpainting for region edits; optional region_prompt names target; CLIPSeg needs consent.", """{"query":{"type":"string"},"operation":{"type":"string"},"media_ref":{"type":"string"},"region_prompt":{"type":"string","maxLength":120}}"""),
        AgentToolDefinition("open_tone_editor", "Open Aura's non-destructive tone editor for a photo.", """{"query":{"type":"string"},"media_ref":{"type":"string"}}"""),
        AgentToolDefinition("open_video_editor", "Open Video Studio; nothing is processed or uploaded until applied there.", """{"query":{"type":"string"},"media_ref":{"type":"string"}}"""),
        AgentToolDefinition("find_continuation_shots", "Suggest related photo sequences from the local library."),
        AgentToolDefinition("save_continuation_set", "Save a suggested group after explicit user intent.", """{"group_index":{"type":"integer","minimum":0},"name":{"type":"string","maxLength":80}}""", listOf("group_index")),
        AgentToolDefinition("move_media_to_trash", "Move explicitly requested media to recoverable Recently Deleted.", """{"query":{"type":"string"},"media_ref":{"type":"string"}}"""),
        AgentToolDefinition("restore_from_trash", "Restore matching media from Recently Deleted.", """{"query":{"type":"string"}}""", listOf("query")),
        AgentToolDefinition("open_settings", "Open Aura settings."),
        AgentToolDefinition("search_web", "Prepare a public web search for separate user confirmation.", """{"query":{"type":"string","maxLength":180}}""", listOf("query")),
    )
}
