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

    @Test
    fun speedRampAcceptsSupportedBoundaryFactors() {
        assertNull(
            VideoEditRequestRules.validate(
                durationMillis = 20_000,
                startMillis = 2_000,
                endMillis = 10_000,
                operation = VideoEditOperation.SPEED_RAMP,
                hasMask = false,
                replacementText = "",
                speedStart = 0.5f,
                speedEnd = 2.0f,
            ),
        )
    }

    @Test
    fun speedRampRejectsNaNAndOutOfRangeFactors() {
        val tooSlow = VideoEditRequestRules.validate(
            20_000, 2_000, 10_000, VideoEditOperation.SPEED_RAMP, false, "", speedStart = 0.49f,
        )
        val tooFast = VideoEditRequestRules.validate(
            20_000, 2_000, 10_000, VideoEditOperation.SPEED_RAMP, false, "", speedEnd = 2.01f,
        )
        val notFinite = VideoEditRequestRules.validate(
            20_000, 2_000, 10_000, VideoEditOperation.SPEED_RAMP, false, "", speedStart = Float.NaN,
        )
        assertEquals("Speed ramp must stay between 0.5x and 2.0x.", tooSlow)
        assertEquals("Speed ramp must stay between 0.5x and 2.0x.", tooFast)
        assertEquals("Speed ramp must stay between 0.5x and 2.0x.", notFinite)
    }


    @Test
    fun audioReplacementRequiresASelectedTrack() {
        assertEquals(
            "Choose an audio track before replacing the soundtrack.",
            VideoEditRequestRules.validate(
                20_000, 0, 20_000, VideoEditOperation.AUDIO_REPLACE, false, "",
            ),
        )
    }

    @Test
    fun audioReplacementRequiresTheFullVideoRange() {
        assertEquals(
            "Soundtrack replacement applies to the full video.",
            VideoEditRequestRules.validate(
                20_000, 1_000, 20_000, VideoEditOperation.AUDIO_REPLACE, false, "",
                hasAudioTrack = true,
            ),
        )
    }

    @Test
    fun audioReplacementAcceptsASelectedTrackForTheFullVideo() {
        assertNull(
            VideoEditRequestRules.validate(
                20_000, 0, 20_000, VideoEditOperation.AUDIO_REPLACE, false, "",
                hasAudioTrack = true,
            ),
        )
    }


    @Test
    fun pipRequiresASecondVideo() {
        assertEquals(
            "Choose a second video for the picture-in-picture overlay.",
            VideoEditRequestRules.validate(
                20_000, 2_000, 10_000, VideoEditOperation.PIP_OVERLAY, false, "",
            ),
        )
    }

    @Test
    fun pipRequiresASupportedCornerAndSize() {
        val badCorner = VideoEditRequestRules.validate(
            20_000, 2_000, 10_000, VideoEditOperation.PIP_OVERLAY, false, "",
            hasOverlayVideo = true, overlayPosition = "center",
        )
        val badSize = VideoEditRequestRules.validate(
            20_000, 2_000, 10_000, VideoEditOperation.PIP_OVERLAY, false, "",
            hasOverlayVideo = true, overlaySizeFraction = 0.5f,
        )
        assertEquals("Choose one of the four picture-in-picture corners.", badCorner)
        assertEquals("Picture-in-picture size must stay between 15% and 45%.", badSize)
    }

    @Test
    fun pipAcceptsASelectedOverlayWithinSupportedBounds() {
        assertNull(
            VideoEditRequestRules.validate(
                20_000, 2_000, 10_000, VideoEditOperation.PIP_OVERLAY, false, "",
                hasOverlayVideo = true, overlayPosition = "top_left", overlaySizeFraction = 0.45f,
            ),
        )
    }

}
