package ai.sakana.aura.gallery.domain.editing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoEditRequestRulesTest {
    @Test
    fun textCleanupRequiresAReviewedMask() {
        val error = VideoEditRequestRules.validate(30_000, 0, 10_000, VideoEditOperation.TEXT_REMOVE, false, "")
        assertEquals("Paint over the text body in the preview before continuing.", error)
    }

    @Test
    fun textReplacementRequiresReplacementCopy() {
        val error = VideoEditRequestRules.validate(30_000, 0, 10_000, VideoEditOperation.TEXT_REPLACE, true, "   ")
        assertEquals("Enter the replacement text.", error)
    }

    @Test
    fun validVideoRequestIsAccepted() {
        val error = VideoEditRequestRules.validate(30_000, 5_000, 20_000, VideoEditOperation.ENHANCE, false, "")
        assertNull(error)
    }

    @Test
    fun textTrackingAnchorMustBeInsideSelectedRange() {
        val error = VideoEditRequestRules.validate(
            durationMillis = 30_000,
            startMillis = 5_000,
            endMillis = 20_000,
            operation = VideoEditOperation.TEXT_REMOVE,
            hasMask = true,
            replacementText = "",
            anchorMillis = 2_000,
        )
        assertEquals("Choose a tracking frame inside the selected edit range.", error)
    }

    @Test
    fun clipsLongerThanTenMinutesAreRejected() {
        val error = VideoEditRequestRules.validate(
            VideoEditRequestRules.MAX_DURATION_MS + 1, 0, 1_000, VideoEditOperation.LIGHT_FIX, false, "",
        )
        assertEquals("Choose a video up to 10 minutes long.", error)
    }
}
