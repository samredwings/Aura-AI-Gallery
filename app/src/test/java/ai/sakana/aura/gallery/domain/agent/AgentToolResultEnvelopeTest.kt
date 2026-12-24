package ai.sakana.aura.gallery.domain.agent

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolResultEnvelopeTest {
    @Test
    fun searchMediaItemsRemainStructuredAndAreSanitizedForBothResponsePaths() {
        val raw = AgentToolResultEnvelope.success(
            "search_media",
            """{"ok":true,"count":1,"items":[{"media_ref":"mref_00000000000000000000000000000007","name":"summer.jpg","type":"photo","folder":"Camera","captured_at":1730000000000}]}""",
        )

        val legacy = JsonParser.parseString(AgentToolResultSanitizer.serialize(listOf("search_media" to raw)))
            .asJsonArray.single().asJsonObject.getAsJsonObject("result")
        val native = JsonParser.parseString(
            AgentToolResultSanitizer.sanitizeForNativeToolResponse("search_media", raw),
        ).asJsonObject

        assertTrue(legacy.get("items").isJsonArray)
        assertTrue(native.get("items").isJsonArray)
        assertEquals("summer.jpg", legacy.getAsJsonArray("items").single().asJsonObject.get("name").asString)
        assertEquals("summer.jpg", native.getAsJsonArray("items").single().asJsonObject.get("name").asString)
        assertFalse(legacy.get("items").isJsonPrimitive)
        assertFalse(native.get("items").isJsonPrimitive)
    }

    @Test
    fun continuationSuggestionsRemainStructuredAndAreSanitizedForBothResponsePaths() {
        val raw = AgentToolResultEnvelope.success(
            "find_continuation_shots",
            """{"ok":true,"suggestions":[{"group_index":0,"count":1,"start_time":1730000000000,"end_time":1730000000000,"media":[{"media_ref":"mref_00000000000000000000000000000009","name":"burst.jpg"}]}]}""",
        )

        val legacy = JsonParser.parseString(AgentToolResultSanitizer.serialize(listOf("find_continuation_shots" to raw)))
            .asJsonArray.single().asJsonObject.getAsJsonObject("result")
        val native = JsonParser.parseString(
            AgentToolResultSanitizer.sanitizeForNativeToolResponse("find_continuation_shots", raw),
        ).asJsonObject

        assertTrue(legacy.get("suggestions").isJsonArray)
        assertTrue(native.get("suggestions").isJsonArray)
        assertEquals(
            "burst.jpg",
            legacy.getAsJsonArray("suggestions").single().asJsonObject
                .getAsJsonArray("media").single().asJsonObject.get("name").asString,
        )
        assertEquals(
            "burst.jpg",
            native.getAsJsonArray("suggestions").single().asJsonObject
                .getAsJsonArray("media").single().asJsonObject.get("name").asString,
        )
    }

    @Test
    fun structuredSearchResultsAreParsedIntoTypedResultModelsBeforeEncoding() {
        val typed = AgentToolResultEnvelope.parseSuccess(
            "search_media",
            """{"ok":true,"count":1,"items":[{"uri":"content://media/external/images/media/7","name":"summer.jpg","type":"photo","folder":"Camera","captured_at":1730000000000}]}""",
        )

        assertTrue(typed is AgentMediaSearchSuccess)
        assertEquals("summer.jpg", (typed as AgentMediaSearchSuccess).items.single().name)

        val typedFailure = AgentActionFailure("search_media", "Permission unavailable")
        assertEquals(
            """{"ok":false,"error":"Permission unavailable"}""",
            AgentToolResultEnvelope.encode(typedFailure),
        )
    }

    @Test
    fun structuredSearchResultsAreParsedIntoTypedResultModelsBeforeEncoding() {
        val typed = AgentToolResultEnvelope.parseSuccess(
            "search_media",
            """{"ok":true,"count":1,"items":[{"media_ref":"mref_00000000000000000000000000000007","name":"summer.jpg","type":"photo","folder":"Camera","captured_at":1730000000000}]}""",
        )

        assertTrue(typed is AgentMediaSearchSuccess)
        assertEquals("summer.jpg", (typed as AgentMediaSearchSuccess).items.single().name)

        val typedFailure = AgentActionFailure("search_media", "Permission unavailable")
        assertEquals(
            """{"ok":false,"error":"Permission unavailable"}""",
            AgentToolResultEnvelope.encode(typedFailure),
        )
    }

    @Test
    fun toolResultSanitizerNeverForwardsRawContentUrisToTheModel() {
        val raw = """{"ok":true,"count":1,"items":[{"uri":"content://media/external/images/media/7","name":"private.jpg","type":"photo","folder":"Camera","captured_at":1730000000000}]}"""
        val sanitized = JsonParser.parseString(
            AgentToolResultSanitizer.sanitizeForNativeToolResponse("search_media", raw),
        ).asJsonObject

        assertFalse(sanitized.get("ok").asBoolean)
        assertFalse(sanitized.toString().contains("content://"))
    }

    @Test
    fun ordinaryToolSuccessRemainsAStringResult() {
        val raw = AgentToolResultEnvelope.success("navigate", "Opened Albums.")
        val safe = JsonParser.parseString(AgentToolResultSanitizer.sanitizeForNativeToolResponse("navigate", raw))
            .asJsonObject

        assertTrue(safe.get("ok").asBoolean)
        assertEquals("Opened Albums.", safe.get("result").asString)
    }

    @Test
    fun failuresUseTheExpectedErrorEnvelope() {
        val raw = AgentToolResultEnvelope.failure("The action failed.")
        val safe = JsonParser.parseString(AgentToolResultSanitizer.sanitizeForNativeToolResponse("navigate", raw))
            .asJsonObject

        assertFalse(safe.get("ok").asBoolean)
        assertEquals("The action failed.", safe.get("error").asString)
    }

    @Test
    fun structuredToolsRejectMalformedOrMissingPayloads() {
        val malformed = runCatching {
            AgentToolResultEnvelope.success("search_media", "not-json")
        }
        val missingPayload = runCatching {
            AgentToolResultEnvelope.success("find_continuation_shots", """{"ok":true,"count":0}""")
        }

        assertTrue(malformed.isFailure)
        assertTrue(missingPayload.isFailure)
    }
}
