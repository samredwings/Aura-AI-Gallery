package ai.sakana.aura.gallery.domain.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentVideoMediaContextPolicyTest {
    @Test
    fun recognizesOnlyExplicitReferencesToTheCurrentlySelectedVideo() {
        listOf(
            "this video", "the video", "current video", "the selected video",
            "this clip", "the clip", "selected clip", AgentVideoMediaContextPolicy.CURRENT_VIDEO_QUERY,
        ).forEach { assertTrue("Expected selected-video reference for '$it'", AgentVideoMediaContextPolicy.isCurrentVideoReference(it)) }

        listOf("", "latest video", "family trip", "VID_20261222_1200.mp4").forEach {
            assertFalse("An explicit search query must not be replaced by current selection: '$it'", AgentVideoMediaContextPolicy.isCurrentVideoReference(it))
        }
    }

    @Test
    fun contextPromptDescribesSelectionMetadataButNeverClaimsVisualInspection() {
        val prompt = AgentVideoMediaContextPolicy.promptWithCurrentVideo("Remove the title card", 92_000L)
        assertTrue(prompt.contains("92000 milliseconds"))
        assertTrue(prompt.contains(AgentVideoMediaContextPolicy.CURRENT_VIDEO_QUERY))
        assertTrue(prompt.contains("cannot inspect video frames"))
        assertTrue(prompt.contains("does not upload, edit or save anything"))
        assertTrue(prompt.endsWith("User request: Remove the title card"))
        assertFalse(prompt.contains("content://"))
    }

    @Test
    fun negativeDurationIsClampedToZero() {
        val prompt = AgentVideoMediaContextPolicy.promptWithCurrentVideo("Edit this", -5L)
        assertTrue(prompt.contains("0 milliseconds"))
    }
}
