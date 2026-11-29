package ai.sakana.aura.gallery.domain.editing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEraseRequestRulesTest {
    @Test
    fun detects_explicit_text_and_watermark_removal_requests() {
        assertTrue(AiEraseRequestRules.shouldAutoDetectText("Remove the text from this image"))
        assertTrue(AiEraseRequestRules.shouldAutoDetectText("Please remove the watermark in the corner"))
        assertTrue(AiEraseRequestRules.shouldAutoDetectText("Clear the writing and captions"))
    }

    @Test
    fun keeps_object_requests_on_manual_brush_selection() {
        assertFalse(AiEraseRequestRules.shouldAutoDetectText("Remove the person in the red jacket"))
        assertFalse(AiEraseRequestRules.shouldAutoDetectText("Erase the car from the background"))
        assertFalse(AiEraseRequestRules.shouldAutoDetectText("Make the background brighter"))
    }

    @Test
    fun matches_whole_terms_without_matching_unrelated_words() {
        assertFalse(AiEraseRequestRules.shouldAutoDetectText("Remove the textured wall"))
        assertTrue(AiEraseRequestRules.shouldAutoDetectText("Remove all subtitles"))
    }
}
