package ai.sakana.aura.gallery.presentation

import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAgentSkillImportTest {
    @Test
    fun accepts_skill_content_at_the_configured_limit() {
        val content = "x".repeat(20_000)

        assertEquals(content, readSkillContentBounded(StringReader(content), 20_000))
    }

    @Test
    fun rejects_oversized_content_after_reading_only_one_character_past_the_limit() {
        val content = "x".repeat(100_000)
        val error = runCatching {
            readSkillContentBounded(StringReader(content), 20_000)
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("20,000 characters"))
    }

    @Test
    fun accepts_empty_content_for_the_domain_parser_to_reject_with_its_own_message() {
        assertEquals("", readSkillContentBounded(StringReader(""), 20_000))
    }

    @Test
    fun warnsOnlyWhenProviderReportsAFileLargerThanAboutTwentyKilobytes() {
        assertTrue(skillFileRequiresSizeWarning(20_481L))
        assertFalse(skillFileRequiresSizeWarning(20_480L))
        assertFalse(skillFileRequiresSizeWarning(12_000L))
        assertFalse(skillFileRequiresSizeWarning(null))
    }

}
