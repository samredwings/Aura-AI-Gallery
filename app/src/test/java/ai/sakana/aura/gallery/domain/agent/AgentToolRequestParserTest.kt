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
            AgentToolRequest.OpenVideoEditor("latest clip", null),
            AgentToolRequestParser.parse("open_video_editor", mapOf("query" to "latest clip")),
        )
    }

    @Test
    fun parsesAnOptionalRegionPromptSeparatelyFromTheRequestedEdit() {
        assertEquals(
            AgentToolRequest.OpenAiErase("current photo", "Change the dress to black", null, "the dress"),
            AgentToolRequestParser.parse(
                "open_ai_erase",
                mapOf("query" to "current photo", "operation" to "Change the dress to black", "region_prompt" to "the dress"),
            ),
        )
        assertEquals(
            AgentToolRequest.OpenAiErase("current photo", "Remove the person", null, ""),
            AgentToolRequestParser.parse(
                "open_ai_erase",
                mapOf("query" to "current photo", "operation" to "Remove the person"),
            ),
        )
    }

    @Test
    fun optionalEnumArgumentsUseTheDeterministicTypedDefaults() {
        assertEquals(
            AgentToolRequest.SearchMedia("beach", MediaQueryType.ALL),
            AgentToolRequestParser.parse("search_media", mapOf("query" to "beach")),
        )
        assertEquals(
            AgentToolRequest.OpenLatestMedia(null, "latest", null),
            AgentToolRequestParser.parse("open_latest_media", mapOf("query" to "latest")),
        )
        assertEquals(
            AgentToolRequest.ScanDuplicates(DuplicateMode.EXACT),
            AgentToolRequestParser.parse("scan_duplicates", emptyMap()),
        )
    }

    @Test
    fun parsesAnUnfilteredLatestMediaRequestAsTheNewestAccessibleItem() {
        assertEquals(
            AgentToolRequest.OpenLatestMedia(LatestMediaType.PHOTO, "", null),
            AgentToolRequestParser.parse("open_latest_media", mapOf("media_type" to "photo")),
        )
    }

    @Test
    fun acceptsOpaqueMediaReferencesForExactTargetActions() {
        val mediaRef = "mref_00000000000000000000000000000007"
        assertEquals(
            AgentToolRequest.OpenLatestMedia(LatestMediaType.PHOTO, "", mediaRef),
            AgentToolRequestParser.parse("open_latest_media", mapOf("media_type" to "photo", "media_ref" to mediaRef)),
        )
        assertEquals(
            AgentToolRequest.OpenToneEditor("", mediaRef),
            AgentToolRequestParser.parse("open_tone_editor", mapOf("media_ref" to mediaRef)),
        )
        assertEquals(
            AgentToolRequest.MoveMediaToTrash("", mediaRef),
            AgentToolRequestParser.parse("move_media_to_trash", mapOf("media_ref" to mediaRef)),
        )
    }

    @Test
    fun rejectsUnknownToolsInvalidEnumsAndMalformedIntegerArguments() {
        assertNull(AgentToolRequestParser.parse("open_latest_media", mapOf("media_ref" to "content://media/1")))
        assertNull(AgentToolRequestParser.parse("move_media_to_trash", mapOf("media_ref" to "mref_bad")))
        assertNull(AgentToolRequestParser.parse("unknown_tool", emptyMap()))
        assertNull(AgentToolRequestParser.parse("search_media", mapOf("query" to "beach", "media_type" to "semantic")))
        assertNull(AgentToolRequestParser.parse("save_continuation_set", mapOf("group_index" to "-1")))
        assertTrue(AgentToolRequestParser.parse("open_settings", emptyMap()) is AgentToolRequest.OpenSettings)
    }
}
