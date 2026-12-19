package ai.sakana.aura.gallery.data.agent

import com.google.ai.edge.litertlm.ToolManager
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraAgentToolProviderTest {
    @Test
    fun publishesOnlyTheSupportedAuraActionSchemasAsValidOpenApiTools() {
        val descriptions = ToolManager(AuraAgentToolProvider.providers()).getToolsDescription()
        val expectedNames = setOf(
            "navigate", "search_media", "open_latest_media", "refresh_library", "analyze_library",
            "scan_duplicates", "open_ai_erase", "open_tone_editor", "find_continuation_shots",
            "save_continuation_set", "move_media_to_trash", "restore_from_trash", "open_settings", "search_web",
        )

        val functions = descriptions.map { it.asJsonObject.getAsJsonObject("function") }
        assertEquals(expectedNames, functions.map { it.get("name").asString }.toSet())
        functions.forEach { function ->
            assertTrue(function.get("description").asString.isNotBlank())
            assertEquals("object", function.getAsJsonObject("parameters").get("type").asString)
            assertTrue(function.getAsJsonObject("parameters").has("properties"))
        }
        assertEquals(14, functions.size)
    }

    @Test
    fun toolProviderNeverExecutesAnAuraActionWithoutTheApprovalFlow() {
        val manager = ToolManager(AuraAgentToolProvider.providers())
        val result = manager.execute("move_media_to_trash", JsonParser.parseString("{\"query\":\"selected\"}").asJsonObject)

        assertTrue(result.toString().contains("explicit approval"))
    }
}
