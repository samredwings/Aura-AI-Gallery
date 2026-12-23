package ai.sakana.aura.gallery.domain.editing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditorCropRulesTest {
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
