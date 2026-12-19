package ai.sakana.aura.gallery.data.agent

import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.ToolProvider
import com.google.ai.edge.litertlm.tool

/**
 * Publishes Aura's bounded action vocabulary to LiteRT-LM. automaticToolCalling remains disabled:
 * the model can propose actions, but the app persists them and waits for explicit user approval.
 */
internal object AuraAgentToolProvider {
    private data class Definition(val name: String, val description: String, val properties: String = "{}", val required: List<String> = emptyList())

    private val definitions = listOf(
        Definition("navigate", "Open a supported Aura gallery destination.", """{"screen":{"type":"string","enum":["photos","albums","people","ai_sets","settings","explore"]}}""", listOf("screen")),
        Definition("search_media", "Find accessible photos or videos by name, folder, or description.", """{"query":{"type":"string"},"media_type":{"type":"string","enum":["photo","video","all"]}}""", listOf("query")),
        Definition("open_latest_media", "Open the newest accessible photo or video matching a query.", """{"media_type":{"type":"string","enum":["photo","video"]},"query":{"type":"string"}}"""),
        Definition("refresh_library", "Refresh Aura's on-device media index."),
        Definition("analyze_library", "Start on-device face and scene analysis for accessible media.", """{"destination":{"type":"string","enum":["people","ai_sets"]}}""", listOf("destination")),
        Definition("scan_duplicates", "Open Optimize and scan accessible media for exact or similar duplicates.", """{"mode":{"type":"string","enum":["exact","similar"]}}"""),
        Definition("open_ai_erase", "Open a matching photo in the non-destructive AI Erase editor.", """{"query":{"type":"string"},"operation":{"type":"string"}}"""),
        Definition("open_tone_editor", "Open a matching photo in Aura's non-destructive tone editor.", """{"query":{"type":"string"}}"""),
        Definition("find_continuation_shots", "Find related photo sequences in the accessible library."),
        Definition("save_continuation_set", "Save a previously displayed continuation group after explicit user intent.", """{"group_index":{"type":"integer","minimum":0},"name":{"type":"string","maxLength":80}}""", listOf("group_index")),
        Definition("move_media_to_trash", "Request a recoverable Recently Deleted review for matching media; never permanently delete.", """{"query":{"type":"string"}}""", listOf("query")),
        Definition("restore_from_trash", "Restore matching media from Aura's Recently Deleted collection.", """{"query":{"type":"string"}}""", listOf("query")),
        Definition("open_settings", "Open Aura Settings."),
        Definition("search_web", "Prepare a web search that still requires a separate user confirmation.", """{"query":{"type":"string","maxLength":240}}""", listOf("query")),
    )

    fun providers(): List<ToolProvider> = definitions.map { definition ->
        tool(object : OpenApiTool {
            override fun getToolDescriptionJsonString(): String = buildString {
                append("{\"name\":\"").append(definition.name)
                append("\",\"description\":\"").append(definition.description.replace("\"", "\\\""))
                append("\",\"parameters\":{\"type\":\"object\",\"properties\":")
                append(definition.properties)
                if (definition.required.isNotEmpty()) {
                    append(",\"required\":[")
                    append(definition.required.joinToString(",") { "\"$it\"" })
                    append(']')
                }
                append("}}")
            }

            override fun execute(paramsJsonString: String): String =
                "{\"ok\":false,\"error\":\"Aura actions require explicit approval in the app.\"}"
        })
    }
}
