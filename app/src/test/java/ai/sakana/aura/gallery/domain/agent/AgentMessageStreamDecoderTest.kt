package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentMessageStreamDecoderTest {
    @Test
    fun exposesOnlyTheTopLevelMessageAndNotToolArguments() {
        val decoder = AgentMessageStreamDecoder()
        assertEquals(
            "I found ",
            decoder.append("""{"message":"I found ","actions":[{"tool":"search_media","arguments":{"query":"secret"}}]}"""),
        )
    }

    @Test
    fun revealsTheMessageAsSoonAsItsStringIsPartiallyAvailable() {
        val decoder = AgentMessageStreamDecoder()
        assertEquals("I found", decoder.append("""{"message":"I found"""))
        assertEquals("I found the photo", decoder.append(" the photo"))
    }

    @Test
    fun waitsUntilMessageIsTheFirstTopLevelProperty() {
        val decoder = AgentMessageStreamDecoder()
        assertNull(decoder.append("""{"actions":[{"tool":"search_media"}],"message":"Later"}"""))
    }

    @Test
    fun decodesEscapedQuotesNewlinesAndUnicode() {
        val decoder = AgentMessageStreamDecoder()
        val json = """{"message":"Quoted: \"word\" and line\nend ✓","actions":[]}"""
        assertEquals("Quoted: \"word\" and line\nend ✓", decoder.append(json))
    }

}
