package ai.sakana.aura.gallery.data.agent

import com.google.gson.JsonParser
import ai.sakana.aura.gallery.domain.agent.WebSearchPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraAgentToolProviderTest {
    @Test
    fun publishesOnlyTheSupportedAuraActionSchemasAsValidOpenApiTools() {
        val descriptions = AuraAgentToolDefinitions.all.map { JsonParser.parseString(it.toOpenApiJsonString()).asJsonObject }
        val expectedNames = setOf(
            "navigate", "search_media", "open_latest_media", "refresh_library", "analyze_library",
            "scan_duplicates", "open_ai_erase", "open_tone_editor", "open_video_editor", "find_continuation_shots",
            "save_continuation_set", "move_media_to_trash", "restore_from_trash", "open_settings", "search_web",
        )

        assertEquals(expectedNames, descriptions.map { it.get("name").asString }.toSet())
        descriptions.forEach { function ->
            assertTrue(function.get("description").asString.isNotBlank())
            assertEquals("object", function.getAsJsonObject("parameters").get("type").asString)
            assertTrue(function.getAsJsonObject("parameters").has("properties"))
        }
        assertEquals(15, descriptions.size)
    }

    @Test
    fun publishedToolSchemasMatchRuntimeNavigationAndWebSearchBounds() {
        val descriptions = AuraAgentToolDefinitions.all.map { JsonParser.parseString(it.toOpenApiJsonString()).asJsonObject }
        val navigate = descriptions.single { it.get("name").asString == "navigate" }
        val supportedScreens = navigate.getAsJsonObject("parameters")
            .getAsJsonObject("properties").getAsJsonObject("screen")
            .getAsJsonArray("enum").map { it.asString }.toSet()
        assertTrue(supportedScreens.containsAll(setOf("favorites", "favourites", "videos", "sets", "trash", "agent")))

        val searchWeb = descriptions.single { it.get("name").asString == "search_web" }
        val maxLength = searchWeb.getAsJsonObject("parameters")
            .getAsJsonObject("properties").getAsJsonObject("query").get("maxLength").asInt
        assertEquals(WebSearchPolicy.MAX_QUERY_LENGTH, maxLength)
    }

    @Test
    fun searchMediaDescriptionOnlyPromisesMetadataMatching() {
        val descriptions = AuraAgentToolDefinitions.all.map { JsonParser.parseString(it.toOpenApiJsonString()).asJsonObject }
        val searchMedia = descriptions.single { it.get("name").asString == "search_media" }

        assertEquals(
            "Find accessible photos or videos by file name, folder, path or MIME type. Results include opaque media_ref tokens, never file URIs.",
            searchMedia.get("description").asString,
        )
    }

    @Test
    fun toolDefinitionsRejectDirectExecutionUntilTheAppApprovalFlowRuns() {
        val result = AuraAgentToolDefinitions.all
            .single { it.name == "move_media_to_trash" }
            .approvalRequiredResult()

        assertTrue(result.contains("explicit approval"))
        assertTrue(result.contains("\"ok\":false"))
    }
}
