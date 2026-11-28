package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEraseSampleSizeTest {
    @Test
    fun keeps_images_at_or_below_the_dimension_limit_full_resolution() {
        assertEquals(1, aiEraseSampleSize(4_096, 3_000))
        assertEquals(1, aiEraseSampleSize(1_920, 1_080))
    }

    @Test
    fun uses_the_smallest_power_of_two_to_bound_large_image_dimensions() {
        assertEquals(2, aiEraseSampleSize(8_192, 4_096))
        assertEquals(4, aiEraseSampleSize(16_000, 12_000))
        assertEquals(8, aiEraseSampleSize(16_385, 8_000))
    }

    @Test
    fun supports_a_custom_dimension_limit() {
        assertEquals(16, aiEraseSampleSize(4_097, 2_000, maxDimension = 512))
    }

    @Test
    fun rejects_invalid_dimensions_and_limits() {
        assertTrue(runCatching { aiEraseSampleSize(0, 1) }.isFailure)
        assertTrue(runCatching { aiEraseSampleSize(1, -1) }.isFailure)
        assertTrue(runCatching { aiEraseSampleSize(1, 1, maxDimension = 0) }.isFailure)
    }
}
