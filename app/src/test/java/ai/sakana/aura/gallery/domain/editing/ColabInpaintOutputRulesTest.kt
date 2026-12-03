package ai.sakana.aura.gallery.domain.editing

import org.junit.Assert.assertThrows
import org.junit.Test

class ColabInpaintOutputRulesTest {
    @Test
    fun acceptsOnlyAnOutputWithTheSameDimensionsAsTheReviewedMask() {
        ColabInpaintOutputRules.requireMatchingDimensions(
            sourceWidth = 1200,
            sourceHeight = 800,
            outputWidth = 1200,
            outputHeight = 800,
        )
    }

    @Test
    fun rejectsAnOutputThatWouldMisalignTheReviewedMask() {
        assertThrows(IllegalArgumentException::class.java) {
            ColabInpaintOutputRules.requireMatchingDimensions(
                sourceWidth = 1200,
                sourceHeight = 800,
                outputWidth = 1024,
                outputHeight = 683,
            )
        }
    }

    @Test
    fun rejectsInvalidImageDimensions() {
        assertThrows(IllegalArgumentException::class.java) {
            ColabInpaintOutputRules.requireMatchingDimensions(1200, 800, 0, 800)
        }
    }
}
