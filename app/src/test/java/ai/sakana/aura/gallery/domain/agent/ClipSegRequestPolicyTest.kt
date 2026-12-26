package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipSegRequestPolicyTest {
    @Test
    fun normalizesAConciseTargetRegionPrompt() {
        assertEquals("the dress", ClipSegRequestPolicy.normalizeRegionPrompt("  the dress  "))
    }

    @Test
    fun treatsBlankPromptAsMissingSoTheUserCanEnterItInTheEditor() {
        assertNull(ClipSegRequestPolicy.normalizeRegionPrompt("  "))
    }

    @Test
    fun rejectsOverlongOrControlCharacterTargetPrompts() {
        assertNull(ClipSegRequestPolicy.normalizeRegionPrompt("x".repeat(ClipSegRequestPolicy.MAX_REGION_PROMPT_LENGTH + 1)))
        assertNull(ClipSegRequestPolicy.normalizeRegionPrompt("dress\nwatermark"))
    }
}
