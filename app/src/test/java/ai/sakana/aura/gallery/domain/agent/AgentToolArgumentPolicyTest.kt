package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolArgumentPolicyTest {
    @Test
    fun acceptsSupportedNavigationAliasesAndRejectsUnknownScreens() {
        assertNull(AgentToolArgumentPolicy.validationError("navigate", mapOf("screen" to "favorites")))
        assertNull(AgentToolArgumentPolicy.validationError("navigate", mapOf("screen" to "ai_sets")))
        assertFalse(AgentToolArgumentPolicy.validationError("navigate", mapOf("screen" to "root_shell")) == null)
    }

    @Test
    fun rejectsMissingBlankAndUnknownArgumentsBeforeApproval() {
        assertFalse(AgentToolArgumentPolicy.validationError("search_media", emptyMap()) == null)
        assertFalse(AgentToolArgumentPolicy.validationError("search_media", mapOf("query" to "  ")) == null)
        assertFalse(AgentToolArgumentPolicy.validationError("search_media", mapOf("query" to "summer", "path" to "/storage/emulated/0")) == null)
        assertFalse(AgentToolArgumentPolicy.validationError("refresh_library", mapOf("arbitrary" to "value")) == null)
    }

    @Test
    fun validatesTheOptionalRegionPromptWithoutChangingTheEditOperation() {
        assertNull(AgentToolArgumentPolicy.validationError(
            "open_ai_erase",
            mapOf("query" to "current photo", "operation" to "Change the dress to black", "region_prompt" to "the dress"),
        ))
        assertNull(AgentToolArgumentPolicy.validationError(
            "open_ai_erase",
            mapOf("query" to "current photo", "operation" to "Remove the person"),
        ))
        assertNull(AgentToolArgumentPolicy.validationError(
            "open_ai_erase",
            mapOf("query" to "current photo", "operation" to "Remove the person", "region_prompt" to ""),
        ))
        assertTrue(AgentToolArgumentPolicy.validationError(
            "open_ai_erase",
            mapOf("query" to "current photo", "operation" to "Remove the person", "region_prompt" to "x".repeat(121)),
        ) != null)
    }

    @Test
    fun validatesMediaTypeAndAnalysisDestinationEnums() {
        assertNull(AgentToolArgumentPolicy.validationError("search_media", mapOf("query" to "summer", "media_type" to "photo")))
        assertNull(AgentToolArgumentPolicy.validationError("search_media", mapOf("query" to "summer", "media_type" to "all")))
        assertFalse(AgentToolArgumentPolicy.validationError("search_media", mapOf("query" to "summer", "media_type" to "document")) == null)
        assertNull(AgentToolArgumentPolicy.validationError("analyze_library", mapOf("destination" to "people")))
        assertFalse(AgentToolArgumentPolicy.validationError("analyze_library", mapOf("destination" to "everything")) == null)
    }

    @Test
    fun openLatestMediaAllowsAnUnfilteredRequestForTheNewestAccessibleItem() {
        assertNull(AgentToolArgumentPolicy.validationError("open_latest_media", mapOf("media_type" to "photo")))
        assertNull(AgentToolArgumentPolicy.validationError("open_latest_media", mapOf("media_type" to "video")))
        assertFalse(AgentToolArgumentPolicy.validationError("open_latest_media", mapOf("media_type" to "audio")) == null)
    }

    @Test
    fun validatesContinuationGroupIndexAsANonNegativeInteger() {
        assertNull(AgentToolArgumentPolicy.validationError("save_continuation_set", mapOf("group_index" to "0")))
        assertNull(AgentToolArgumentPolicy.validationError("save_continuation_set", mapOf("group_index" to "5", "name" to "Weekend")))
        assertFalse(AgentToolArgumentPolicy.validationError("save_continuation_set", mapOf("group_index" to "-1")) == null)
        assertFalse(AgentToolArgumentPolicy.validationError("save_continuation_set", mapOf("group_index" to "1.5")) == null)
        assertFalse(AgentToolArgumentPolicy.validationError("save_continuation_set", mapOf("group_index" to "2", "name" to "x".repeat(81))) == null)
    }

    @Test
    fun enforcesTheSameWebSearchLimitAsTheRuntimePolicy() {
        assertNull(AgentToolArgumentPolicy.validationError("search_web", mapOf("query" to "public topic")))
        assertFalse(AgentToolArgumentPolicy.validationError("search_web", mapOf("query" to "x".repeat(WebSearchPolicy.MAX_QUERY_LENGTH + 1))) == null)
    }

    @Test
    fun nativeToolCallsUseTheSamePerToolArgumentValidationAsLegacyResponses() {
        val valid = listOf(AgentNativeToolCall("search_media", mapOf("query" to "summer", "media_type" to "photo")))
        val invalid = listOf(AgentNativeToolCall("search_media", mapOf("media_type" to "photo")))
        assertTrue(AgentResponseParser.canRepresentNativeToolCalls(valid))
        assertFalse(AgentResponseParser.canRepresentNativeToolCalls(invalid))
    }

    @Test
    fun legacyParserRejectsMalformedActionAndExplainsThatNothingWasRun() {
        val response = AgentResponseParser.parse(
            """{"message":"Opening your settings.","actions":[{"tool":"search_media","arguments":{"media_type":"photo"}}]}""",
        )
        assertTrue(response.actions.isEmpty())
        assertTrue(response.message.contains("couldn't safely prepare"))
    }

    @Test
    fun invalidActionWarningIsPreservedWhenTheModelMessageIsAtTheLengthLimit() {
        val response = AgentResponseParser.parse(
            """{"message":"${"x".repeat(AgentResponseParser.MAX_MESSAGE_LENGTH)}","actions":[{"tool":"search_media","arguments":{}}]}""",
        )
        assertTrue(response.message.contains("couldn't safely prepare"))
        assertTrue(response.message.length <= AgentResponseParser.MAX_MESSAGE_LENGTH)
    }

    @Test
    fun parserKeepsValidActionsAndReportsInvalidOnesWithoutExecutingThem() {
        val response = AgentResponseParser.parse(
            """{"message":"I found your media.","actions":[{"tool":"open_settings","arguments":{}},{"tool":"search_media","arguments":{"media_type":"photo"}}]}""",
        )
        assertEquals("open_settings", response.actions.single().tool)
        assertTrue(response.message.contains("couldn't safely prepare"))
    }
}
