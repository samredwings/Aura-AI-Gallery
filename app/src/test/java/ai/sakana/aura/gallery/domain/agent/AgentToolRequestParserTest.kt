package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolRequestParserTest {
    @Test
    fun parsesValidatedActionArgumentsIntoTypedRequests() {
        assertEquals(
            AgentToolRequest.SearchMedia("beach", MediaQueryType.ALL),
            AgentToolRequestParser.parse("search_media", mapOf("query" to "beach", "media_type" to "all")),
        )
        assertEquals(
            AgentToolRequest.SaveContinuationSet(2, "Vacation"),
            AgentToolRequestParser.parse("save_continuation_set", mapOf("group_index" to "2", "name" to "Vacation")),
        )
        assertEquals(
            AgentToolRequest.OpenVideoEditor("latest clip"),
            AgentToolRequestParser.parse("open_video_editor", mapOf("query" to "latest clip")),
        )
    }

    @Test
    fun optionalEnumArgumentsUseTheDeterministicTypedDefaults() {
        assertEquals(
            AgentToolRequest.SearchMedia("beach", MediaQueryType.ALL),
            AgentToolRequestParser.parse("search_media", mapOf("query" to "beach")),
        )
        assertEquals(
            AgentToolRequest.OpenLatestMedia(LatestMediaType.PHOTO, "latest"),
            AgentToolRequestParser.parse("open_latest_media", mapOf("query" to "latest")),
        )
        assertEquals(
            AgentToolRequest.ScanDuplicates(DuplicateMode.EXACT),
            AgentToolRequestParser.parse("scan_duplicates", emptyMap()),
        )
    }

    @Test
    fun rejectsUnknownToolsInvalidEnumsAndMalformedIntegerArguments() {
        assertNull(AgentToolRequestParser.parse("unknown_tool", emptyMap()))
        assertNull(AgentToolRequestParser.parse("search_media", mapOf("query" to "beach", "media_type" to "semantic")))
        assertNull(AgentToolRequestParser.parse("save_continuation_set", mapOf("group_index" to "-1")))
        assertTrue(AgentToolRequestParser.parse("open_settings", emptyMap()) is AgentToolRequest.OpenSettings)
    }
}
