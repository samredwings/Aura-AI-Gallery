package ai.sakana.aura.gallery.domain.editing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorCropRulesTest {
    @Test
    fun centeredPresetCropUsesTheRequestedSourceAspectRatio() {
        val square = EditorCropRules.centerCropNormalized(4000, 3000, 1f)
            ?: error("Square preset should produce a crop.")
        assertEquals(0.125f, square.left, 0.0001f)
        assertEquals(0f, square.top, 0.0001f)
        assertEquals(0.875f, square.right, 0.0001f)
        assertEquals(1f, square.bottom, 0.0001f)
        val squarePixelWidth = (square.right - square.left) * 4000
        val squarePixelHeight = (square.bottom - square.top) * 3000
        assertEquals(1f, squarePixelWidth / squarePixelHeight, 0.0001f)

        val landscape = EditorCropRules.centerCropNormalized(3000, 4000, 16f / 9f)
            ?: error("16:9 preset should produce a crop.")
        val pixelRatio = ((landscape.right - landscape.left) * 3000) /
            ((landscape.bottom - landscape.top) * 4000)
        assertEquals(16f / 9f, pixelRatio, 0.0001f)
    }

    @Test
    fun allAspectLockedHandlesPreserveRatioAndRemainInsideSource() {
        val initial = NormalizedCropRect(0.2f, 0.3f, 0.8f, 0.7f)
        val cases = listOf(
            FreeformCropHandle.TOP_LEFT to (0.1f to 0.2f),
            FreeformCropHandle.TOP to (0.5f to 0.2f),
            FreeformCropHandle.TOP_RIGHT to (0.9f to 0.2f),
            FreeformCropHandle.RIGHT to (0.9f to 0.5f),
            FreeformCropHandle.BOTTOM_RIGHT to (0.9f to 0.8f),
            FreeformCropHandle.BOTTOM to (0.5f to 0.8f),
            FreeformCropHandle.BOTTOM_LEFT to (0.1f to 0.8f),
            FreeformCropHandle.LEFT to (0.1f to 0.5f),
        )
        cases.forEach { (handle, point) ->
            val resized = EditorCropRules.resizeFreeformCropWithAspect(
                selection = initial,
                handle = handle,
                normalizedX = point.first,
                normalizedY = point.second,
                sourceWidth = 4000,
                sourceHeight = 3000,
                targetAspectRatio = 2f,
            ) ?: error("$handle should return a valid aspect-locked crop.")
            assertEquals(handle.name, 2f, ((resized.right - resized.left) * 4000f) /
                ((resized.bottom - resized.top) * 3000f), 0.001f)
            assertTrue(resized.left >= 0f && resized.top >= 0f)
            assertTrue(resized.right <= 1f && resized.bottom <= 1f)
        }
    }

    @Test
    fun aspectLockedResizeRejectsInvalidInputAndEnforcesMinimumCropSize() {
        val initial = NormalizedCropRect(0.2f, 0.3f, 0.8f, 0.7f)
        assertNull(
            EditorCropRules.resizeFreeformCropWithAspect(
                initial, FreeformCropHandle.RIGHT, Float.NaN, 0.5f, 4000, 3000, 2f,
            ),
        )
        val minimum = EditorCropRules.resizeFreeformCropWithAspect(
            initial, FreeformCropHandle.RIGHT, 0.205f, 0.5f, 4000, 3000, 2f,
        ) ?: error("The crop should stay above the minimum extent.")
        assertTrue(minimum.right - minimum.left >= 0.02f)
        assertTrue(minimum.bottom - minimum.top >= 0.02f)
        assertEquals(2f, ((minimum.right - minimum.left) * 4000f) /
            ((minimum.bottom - minimum.top) * 3000f), 0.001f)
    }

    @Test
    fun movingFreeformSelectionKeepsItsSizeAndClampsToImageBounds() {
        val initial = NormalizedCropRect(0.2f, 0.2f, 0.8f, 0.8f)
        val movedToBottomRight = EditorCropRules.moveFreeformCrop(initial, 0.5f, 0.5f)
            ?: error("A valid crop should remain movable.")
        assertEquals(0.4f, movedToBottomRight.left, 0.0001f)
        assertEquals(0.4f, movedToBottomRight.top, 0.0001f)
        assertEquals(1f, movedToBottomRight.right, 0.0001f)
        assertEquals(1f, movedToBottomRight.bottom, 0.0001f)

        val movedToTopLeft = EditorCropRules.moveFreeformCrop(initial, -0.5f, -0.5f)
            ?: error("A valid crop should remain movable.")
        assertEquals(0f, movedToTopLeft.left, 0.0001f)
        assertEquals(0f, movedToTopLeft.top, 0.0001f)
        assertEquals(0.6f, movedToTopLeft.right, 0.0001f)
        assertEquals(0.6f, movedToTopLeft.bottom, 0.0001f)
        assertNull(EditorCropRules.moveFreeformCrop(initial, Float.NaN, 0f))
    }

    @Test
    fun eachFreeformHandleResizesOnlyItsExpectedEdges() {
        val initial = NormalizedCropRect(0.2f, 0.2f, 0.8f, 0.8f)
        val cases = listOf(
            Triple(FreeformCropHandle.TOP_LEFT, 0.1f to 0.1f, NormalizedCropRect(0.1f, 0.1f, 0.8f, 0.8f)),
            Triple(FreeformCropHandle.TOP, 0.5f to 0.1f, NormalizedCropRect(0.2f, 0.1f, 0.8f, 0.8f)),
            Triple(FreeformCropHandle.TOP_RIGHT, 0.9f to 0.1f, NormalizedCropRect(0.2f, 0.1f, 0.9f, 0.8f)),
            Triple(FreeformCropHandle.RIGHT, 0.9f to 0.5f, NormalizedCropRect(0.2f, 0.2f, 0.9f, 0.8f)),
            Triple(FreeformCropHandle.BOTTOM_RIGHT, 0.9f to 0.9f, NormalizedCropRect(0.2f, 0.2f, 0.9f, 0.9f)),
            Triple(FreeformCropHandle.BOTTOM, 0.5f to 0.9f, NormalizedCropRect(0.2f, 0.2f, 0.8f, 0.9f)),
            Triple(FreeformCropHandle.BOTTOM_LEFT, 0.1f to 0.9f, NormalizedCropRect(0.1f, 0.2f, 0.8f, 0.9f)),
            Triple(FreeformCropHandle.LEFT, 0.1f to 0.5f, NormalizedCropRect(0.1f, 0.2f, 0.8f, 0.8f)),
        )
        cases.forEach { (handle, point, expected) ->
            assertEquals(
                handle.name,
                expected,
                EditorCropRules.resizeFreeformCrop(initial, handle, point.first, point.second),
            )
        }
    }

    @Test
    fun normalizedCropClampingToleratesFloatRoundingButRejectsSmallerSelections() {
        val exactMinimum = NormalizedCropRect(0.2f, 0.2f, 0.22f, 0.22f)
        assertEquals(exactMinimum, exactMinimum.clamped())
        assertNull(NormalizedCropRect(0.2f, 0.2f, 0.219f, 0.22f).clamped())
    }

    @Test
    fun freeformResizePreservesMinimumCropExtent() {
        val result = EditorCropRules.resizeFreeformCrop(
            NormalizedCropRect(0.2f, 0.2f, 0.8f, 0.8f),
            FreeformCropHandle.LEFT,
            1f,
            0.5f,
        )
        assertEquals(0.78f, result?.left ?: -1f, 0.0001f)
        assertEquals(0.8f, result?.right ?: -1f, 0.0001f)
        assertNull(
            EditorCropRules.resizeFreeformCrop(
                NormalizedCropRect(0.2f, 0.2f, 0.8f, 0.8f),
                FreeformCropHandle.RIGHT,
                Float.NaN,
                0.5f,
            ),
        )
    }

    @Test
    fun `wide image square crop is centered`() {
        assertEquals(CropBounds(left = 500, top = 0, width = 3000, height = 3000), EditorCropRules.centerCrop(4000, 3000, 1f))
    }

    @Test
    fun `portrait ratio crops the width of a landscape image`() {
        assertEquals(CropBounds(left = 800, top = 0, width = 2400, height = 3000), EditorCropRules.centerCrop(4000, 3000, 0.8f))
    }

    @Test
    fun `slightly taller target ratio crops the height`() {
        assertEquals(CropBounds(left = 0, top = 125, width = 3000, height = 3750), EditorCropRules.centerCrop(3000, 4000, 0.8f))
    }

    @Test
    fun `invalid dimensions and crop ratios are rejected`() {
        assertNull(EditorCropRules.centerCrop(0, 3000, 1f))
        assertNull(EditorCropRules.centerCrop(4000, 3000, 0f))
        assertNull(EditorCropRules.centerCrop(4000, 3000, Float.NaN))
    }

    @Test
    fun `rotation is normalized to a clockwise right angle`() {
        assertEquals(90, EditorCropRules.normalizeRotation(450))
        assertEquals(270, EditorCropRules.normalizeRotation(-90))
        assertEquals(0, EditorCropRules.normalizeRotation(720))
    }

    @Test fun freeformSelectionMapsNormalizedEdgesToExactSourcePixels() {
        assertEquals(CropBounds(400, 300, 2400, 1200), EditorCropRules.freeformCrop(4000, 3000, NormalizedCropRect(0.1f, 0.1f, 0.7f, 0.5f)))
    }

    @Test fun freeformSelectionClampsToTheSourceWithoutExceedingItsEdges() {
        assertEquals(CropBounds(0, 0, 4000, 3000), EditorCropRules.freeformCrop(4000, 3000, NormalizedCropRect(-1f, -1f, 2f, 2f)))
    }

    @Test fun rejectsNonFiniteOrDegenerateFreeformSelections() {
        assertNull(EditorCropRules.freeformCrop(4000, 3000, NormalizedCropRect(Float.NaN, 0f, 1f, 1f)))
        assertNull(EditorCropRules.freeformCrop(4000, 3000, NormalizedCropRect(0.4f, 0.4f, 0.41f, 0.41f)))
    }

}
