package ai.sakana.aura.gallery.domain.editing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoMaskCoordinateMapperTest {
    @Test fun keeps_landscape_preview_points_in_encoded_coordinates() {
        assertEquals(
            NormalizedVideoPoint(0.2f, 0.7f),
            VideoMaskCoordinateMapper.toEncodedFrame(NormalizedVideoPoint(0.2f, 0.7f), 0),
        )
    }

    @Test fun maps_clockwise_rotated_portrait_preview_back_to_landscape_source() {
        assertEquals(
            NormalizedVideoPoint(0.75f, 0.8f),
            VideoMaskCoordinateMapper.toEncodedFrame(NormalizedVideoPoint(0.2f, 0.75f), 90),
        )
    }

    @Test fun maps_half_turn_and_counter_clockwise_rotation() {
        assertEquals(NormalizedVideoPoint(0.8f, 0.25f), VideoMaskCoordinateMapper.toEncodedFrame(NormalizedVideoPoint(0.2f, 0.75f), 180))
        assertEquals(NormalizedVideoPoint(0.25f, 0.2f), VideoMaskCoordinateMapper.toEncodedFrame(NormalizedVideoPoint(0.2f, 0.75f), 270))
    }

    @Test fun clamps_out_of_range_pointer_coordinates() {
        assertEquals(NormalizedVideoPoint(1f, 0f), VideoMaskCoordinateMapper.toEncodedFrame(NormalizedVideoPoint(2f, -1f), 0))
    }

    @Test fun enforces_the_same_source_limits_as_the_colab_endpoint() {
        assertTrue(VideoMaskCoordinateMapper.isSupportedSourceSize(1920, 1080))
        assertTrue(VideoMaskCoordinateMapper.isSupportedSourceSize(2560, 1638))
        assertFalse(VideoMaskCoordinateMapper.isSupportedSourceSize(2561, 1080))
        assertFalse(VideoMaskCoordinateMapper.isSupportedSourceSize(2560, 1640))
        assertFalse(VideoMaskCoordinateMapper.isSupportedSourceSize(0, 100))
    }
}
