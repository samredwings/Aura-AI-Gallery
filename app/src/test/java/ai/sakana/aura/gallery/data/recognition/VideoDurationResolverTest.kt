package ai.sakana.aura.gallery.data.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoDurationResolverTest {
    @Test
    fun `prefers positive MediaStore duration`() {
        assertEquals(12_345L, VideoDurationResolver.resolve(12_345L, "9999", 8_000_000L))
    }

    @Test
    fun `falls back to valid retriever metadata when MediaStore duration is absent`() {
        assertEquals(9_876L, VideoDurationResolver.resolve(0L, "9876", 8_000_000L))
    }

    @Test
    fun `falls back to video track duration when retriever metadata is missing`() {
        assertEquals(8_765L, VideoDurationResolver.resolve(0L, null, 8_765_432L))
    }

    @Test
    fun `ignores malformed negative and sub millisecond duration candidates`() {
        assertNull(VideoDurationResolver.resolve(0L, "not-a-duration", 999L))
        assertNull(VideoDurationResolver.resolve(-1L, "-10", -1L))
    }
}
