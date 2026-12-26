package ai.sakana.aura.gallery.data.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipSegGradioResponseParserTest {
    @Test
    fun readsEventIdFromGradioQueueResponse() {
        assertEquals("event_123-abc", ClipSegGradioResponseParser.parseEventId("{\"event_id\":\"event_123-abc\"}"))
    }

    @Test
    fun extractsMaskUrlFromCompletedGradioEventStream() {
        val stream = "event: complete\ndata: [{\"type\":\"matplotlib\",\"plot\":\"ignored\"},{\"url\":\"https://taesiri-clipseg.hf.space/c/file=/tmp/mask.png\",\"mime_type\":\"image/png\"},{\"url\":\"https://taesiri-clipseg.hf.space/gradio_api/file=tmp/output.png\"}]\n\n"
        assertEquals(
            "https://taesiri-clipseg.hf.space/c/file=/tmp/mask.png",
            ClipSegGradioResponseParser.parseMaskUrl(stream),
        )
    }

    @Test
    fun rejectsMaskUrlsThatLeaveThePinnedSpaceOrigin() {
        val stream = "event: complete\ndata: [{},{\"url\":\"https://attacker.example/mask.png\"},{}]\n\n"
        assertTrue(runCatching { ClipSegGradioResponseParser.parseMaskUrl(stream) }.isFailure)
    }

    @Test
    fun rejectsFailedOrIncompleteEvents() {
        assertTrue(runCatching { ClipSegGradioResponseParser.parseMaskUrl("event: error\ndata: failed\n\n") }.isFailure)
        assertTrue(runCatching { ClipSegGradioResponseParser.parseMaskUrl("event: generating\ndata: null\n\n") }.isFailure)
    }
}
