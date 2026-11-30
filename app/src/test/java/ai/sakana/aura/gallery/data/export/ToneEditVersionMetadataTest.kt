package ai.sakana.aura.gallery.data.export

import ai.sakana.aura.gallery.domain.editing.EditParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneEditVersionMetadataTest {
    @Test
    fun recordsSeparateSourceAndDerivativeWithToneOperationAndParameters() {
        val params = EditParams(brightness = 0.12f, contrast = -0.2f, saturation = 0.4f, warmth = 0.1f)

        val version = ToneEditVersionMetadata.create(
            sourceContentUri = "content://media/original/42",
            versionContentUri = "content://media/edited/99",
            params = params,
            rotationDegrees = 90,
            cropAspectRatio = 1.5f,
            createdAtEpochMillis = 1_700_000_000_000L,
        )

        assertEquals("content://media/original/42", version.sourceContentUri)
        assertEquals("content://media/edited/99", version.versionContentUri)
        assertEquals("TONE_EDIT", version.operation)
        assertEquals(ToneEditVersionMetadata.MODEL_ID, version.modelId)
        assertTrue(version.prompt.contains("\"brightness\":0.120"))
        assertTrue(version.prompt.contains("rotation=90"))
        assertTrue(version.prompt.contains("cropAspectRatio=1.5000"))
        assertEquals(1_700_000_000_000L, version.createdAtEpochMillis)
    }

    @Test
    fun rejectsSourceAndDerivativeUriCollision() {
        val error = runCatching {
            ToneEditVersionMetadata.create(
                sourceContentUri = "content://media/42",
                versionContentUri = "content://media/42",
                params = EditParams(),
                rotationDegrees = 0,
                cropAspectRatio = null,
                createdAtEpochMillis = 1L,
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("separate file"))
    }

    @Test
    fun rejectsMalformedCropMetadata() {
        val error = runCatching {
            ToneEditVersionMetadata.create(
                sourceContentUri = "content://media/original",
                versionContentUri = "content://media/edited",
                params = EditParams(),
                rotationDegrees = 0,
                cropAspectRatio = Float.NaN,
                createdAtEpochMillis = 1L,
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("positive finite"))
    }
}
