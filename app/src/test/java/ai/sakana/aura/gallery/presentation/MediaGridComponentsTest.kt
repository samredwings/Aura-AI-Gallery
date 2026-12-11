package ai.sakana.aura.gallery.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaGridComponentsTest {
    @Test
    fun durationLabelFormatsShortClips() {
        assertEquals("00:00", durationLabel(0L))
        assertEquals("00:01", durationLabel(1_000L))
        assertEquals("01:05", durationLabel(65_000L))
        assertEquals("59:59", durationLabel(3_599_000L))
    }

    @Test
    fun durationLabelIncludesHoursForLongClips() {
        assertEquals("1:00:00", durationLabel(3_600_000L))
        assertEquals("2:03:04", durationLabel(7_384_000L))
    }

    @Test
    fun durationLabelClampsNegativeDurationsToZero() {
        assertEquals("00:00", durationLabel(-5_000L))
    }
    
    @Test
    fun longPressAddsAnImageToTheCurrentSelection() {
        assertEquals(setOf("photo://one"), toggleMediaSelection(emptySet(), "photo://one"))
        assertEquals(
            setOf("photo://one", "photo://two"),
            toggleMediaSelection(setOf("photo://one"), "photo://two"),
        )
    }

    @Test
    fun longPressOnAnAlreadySelectedImageDeselectsOnlyThatImage() {
        assertEquals(
            setOf("photo://two"),
            toggleMediaSelection(setOf("photo://one", "photo://two"), "photo://one"),
        )
    }
}
