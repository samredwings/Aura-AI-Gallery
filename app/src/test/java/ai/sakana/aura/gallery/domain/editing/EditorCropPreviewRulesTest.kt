package ai.sakana.aura.gallery.domain.editing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditorCropPreviewRulesTest {
    @Test fun `square crop frame is centred inside a fitted landscape image`() {
        assertEquals(
            CropPreviewFrame(left = 250f, top = 0f, right = 750f, bottom = 500f),
            EditorCropPreviewRules.frame(1000f, 500f, 4000, 2000, 1f),
        )
    }

    @Test fun `portrait crop frame is centred inside a fitted landscape image`() {
        assertEquals(
            CropPreviewFrame(left = 300f, top = 0f, right = 700f, bottom = 500f),
            EditorCropPreviewRules.frame(1000f, 500f, 4000, 2000, 0.8f),
        )
    }

    @Test fun `quarter turn swaps source dimensions for the crop preview`() {
        assertEquals(
            CropPreviewSourceSize(width = 2000, height = 4000),
            EditorCropPreviewRules.rotatedSourceSize(4000, 2000, 90),
        )
        assertEquals(
            CropPreviewSourceSize(width = 4000, height = 2000),
            EditorCropPreviewRules.rotatedSourceSize(4000, 2000, 180),
        )
        assertEquals(
            CropPreviewSourceSize(width = 2000, height = 4000),
            EditorCropPreviewRules.rotatedSourceSize(4000, 2000, -90),
        )
    }

    @Test fun `rejects invalid preview geometry and aspect ratios`() {
        assertNull(EditorCropPreviewRules.frame(0f, 500f, 4000, 2000, 1f))
        assertNull(EditorCropPreviewRules.frame(1000f, 500f, 0, 2000, 1f))
        assertNull(EditorCropPreviewRules.frame(1000f, 500f, 4000, 2000, Float.NaN))
    }
}
