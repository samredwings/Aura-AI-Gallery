package ai.sakana.aura.gallery.data.export

import ai.sakana.aura.gallery.domain.editing.EditParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

class MediaEditorExporterTest {
    @Test fun decodeSamplingCapsTheLongestEdgeAt4096Pixels() {
        assertEquals(1, ImageDecodeSamplePolicy.inSampleSize(4096, 3072))
        assertEquals(2, ImageDecodeSamplePolicy.inSampleSize(4097, 3072))
        assertEquals(2, ImageDecodeSamplePolicy.inSampleSize(8191, 6144))
        assertEquals(2, ImageDecodeSamplePolicy.inSampleSize(8192, 6144))
        assertEquals(4, ImageDecodeSamplePolicy.inSampleSize(8193, 6144))
    }

    @Test fun decodeSamplingRejectsInvalidImageDimensions() {
        assertThrows(IllegalArgumentException::class.java) {
            ImageDecodeSamplePolicy.inSampleSize(0, 3000)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ImageDecodeSamplePolicy.inSampleSize(3000, -1)
        }
    }

    private class FakeSink(
        private val failOpen: Boolean = false,
        private val failFinalize: Boolean = false,
        private val returnedHandle: String = "h1",
    ) : PendingMediaSink {
        val events = mutableListOf<String>()
        val bytes = ByteArrayOutputStream()
        override fun createPending(displayName: String, mimeType: String, relativePath: String): String? {
            events += "pending:$relativePath"; return returnedHandle
        }
        override fun openOutput(handle: String): OutputStream? = if (failOpen) null else bytes
        override fun finalize(handle: String) {
            events += "finalize"
            if (failFinalize) error("MediaStore did not publish the pending item.")
        }
        override fun discard(handle: String) { events += "discard" }
    }

    @Test fun writerRejectsSourceHandleCollisionWithoutDiscardingTheOriginal() {
        val sourceHandle = "content://media/external/images/media/42"
        val sink = FakeSink(returnedHandle = sourceHandle)
        var writerCalled = false

        val error = assertThrows(IllegalStateException::class.java) {
            AtomicMediaWriter.write(
                sink = sink,
                displayName = "edited.jpg",
                mimeType = "image/jpeg",
                relativePath = "Pictures/Aura Edits",
                writer = { writerCalled = true; it.write(byteArrayOf(9, 8, 7)) },
                sourceHandle = sourceHandle,
            )
        }

        assertTrue(error.message.orEmpty().contains("original photo cannot be overwritten"))
        assertFalse(writerCalled)
        assertEquals(0, sink.bytes.size())
        // A colliding handle may be the original item, so it must never be removed as cleanup.
        assertEquals(listOf("pending:Pictures/Aura Edits"), sink.events)
    }

    @Test fun writerAllowsNewOutputHandleWhenSourceIsProvided() {
        val sink = FakeSink()
        val result = AtomicMediaWriter.write(
            sink = sink,
            displayName = "edited.jpg",
            mimeType = "image/jpeg",
            relativePath = "Pictures/Aura Edits",
            writer = { it.write(byteArrayOf(1, 2, 3)) },
            sourceHandle = "content://media/external/images/media/original",
        )

        assertEquals("h1", result)
        assertEquals(3, sink.bytes.size())
        assertEquals(listOf("pending:Pictures/Aura Edits", "finalize"), sink.events)
    }

    @Test fun successfulWriteGoesPendingThenFinal() {
        val sink = FakeSink()
        val progress = mutableListOf<Int>()
        val handle = AtomicMediaWriter.write(sink, "a.jpg", "image/jpeg", "Pictures/Aura Edits", { it.write(byteArrayOf(1, 2, 3)) }, onProgress = { progress += it })
        assertEquals("h1", handle)
        assertEquals(listOf("pending:Pictures/Aura Edits", "finalize"), sink.events)
        assertEquals(3, sink.bytes.size())
        assertEquals(100, progress.last())
        assertEquals(progress.sorted(), progress)
    }

    @Test fun finalizeFailureDiscardsPendingOutputInsteadOfReportingSuccess() {
        val sink = FakeSink(failFinalize = true)

        val error = assertThrows(IllegalStateException::class.java) {
            AtomicMediaWriter.write(
                sink = sink,
                displayName = "edited.jpg",
                mimeType = "image/jpeg",
                relativePath = "Pictures/Aura Edits",
                writer = { it.write(byteArrayOf(1, 2, 3)) },
                sourceHandle = "content://media/original",
            )
        }

        assertTrue(error.message.orEmpty().contains("did not publish"))
        assertEquals(listOf("pending:Pictures/Aura Edits", "finalize", "discard"), sink.events)
        assertEquals(3, sink.bytes.size())
    }

    @Test fun writerFailureDeletesPendingRecordAndNeverFinalizes() {
        val sink = FakeSink()
        assertThrows(IOException::class.java) {
            AtomicMediaWriter.write(sink, "a.jpg", "image/jpeg", "Pictures/X", { throw IOException("disk full") })
        }
        assertEquals(listOf("pending:Pictures/X", "discard"), sink.events)
    }

    @Test fun unopenableOutputDeletesPendingRecord() {
        val sink = FakeSink(failOpen = true)
        assertThrows(IllegalStateException::class.java) { AtomicMediaWriter.write(sink, "a.jpg", "image/jpeg", "Pictures/X", {}) }
        assertTrue("discard" in sink.events)
        assertFalse("finalize" in sink.events)
    }

    @Test fun postProcessFailureDeletesPendingRecord() {
        val sink = FakeSink()
        assertThrows(IllegalArgumentException::class.java) {
            AtomicMediaWriter.write(sink, "a.jpg", "image/jpeg", "Pictures/X", { it.write(1) }, postProcess = { throw IllegalArgumentException("exif") })
        }
        assertEquals("discard", sink.events.last())
    }

    @Test fun exifCopyKeepsAllowedTagsAndSkipsSoftware() {
        val source = mapOf(
            "DateTimeOriginal" to "2026:01:02 03:04:05", "Orientation" to "6", "Make" to "Acme", "Model" to "Cam 1",
            "GPSLatitude" to "10/1,0/1,0/1", "GPSLatitudeRef" to "N", "Software" to "EditorX", "UserComment" to "old",
        )
        val target = mutableMapOf<String, String>()
        val written = ExifTagPolicy.copy({ source[it] }, { k, v -> target[k] = v })
        assertEquals("6", target["Orientation"])
        assertEquals("2026:01:02 03:04:05", target["DateTimeOriginal"])
        assertEquals("N", target["GPSLatitudeRef"])
        assertFalse(target.containsKey("Software"))
        assertFalse(target.containsKey("UserComment"))
        assertEquals(target.keys.toList(), written)
    }

    @Test fun exifCopyOfPhotoWithoutExifWritesNothing() {
        assertTrue(ExifTagPolicy.copy({ null }, { _, _ -> error("must not write") }).isEmpty())
    }

    @Test fun editHistoryJsonHasExpectedShape() {
        val json = EditMetadataJson.build("Warm \"sunset\"", EditParams(0.1f, -0.25f, 0f, 0.5f))
        assertEquals(
            "{\"editor\":\"Aura\",\"preset\":\"Warm \\\"sunset\\\"\",\"params\":{\"brightness\":0.100,\"contrast\":-0.250,\"saturation\":0.000,\"warmth\":0.500}}",
            json,
        )
    }

    @Test fun editHistoryJsonStaysAscii() {
        val json = EditMetadataJson.build("Caf\u00e9", EditParams())
        assertTrue(json.all { it.code in 0x20..0x7E })
        assertTrue(json.contains("\\u00e9"))
    }

    @Test fun exportLocationIsSanitized() {
        assertEquals("Pictures/Aura Edits", ExportLocation.sanitize(null))
        assertEquals("Pictures/AuraGallery", ExportLocation.sanitize("Pictures/AuraGallery"))
        assertEquals("Pictures/My Trip", ExportLocation.sanitize("My Trip"))
        assertEquals("DCIM/Aura", ExportLocation.sanitize("/DCIM//Aura/"))
        assertEquals(ExportLocation.DEFAULT, ExportLocation.sanitize("Pictures/../../etc"))
        assertEquals(ExportLocation.DEFAULT, ExportLocation.sanitize("Pictures"))
        assertEquals("Pictures/ab", ExportLocation.sanitize("Pictures/a*b?"))
    }

    @Test fun exportOptionsUseSavedQualityFolderAndEditMetadataPreferences() {
        val params = EditParams(brightness = 0.1f, contrast = -0.2f, saturation = 0.3f, warmth = 0.4f)
        val settings = ExportSettings(
            quality = 87,
            relativePath = ExportLocation.AURA_GALLERY,
            includeEditHistory = true,
        )

        val options = ExportOptions.from(settings, presetName = "Custom edit", params = params)

        assertEquals(87, options.quality)
        assertEquals(ExportLocation.AURA_GALLERY, options.relativePath)
        assertTrue(options.includeEditHistory)
        assertEquals("Custom edit", options.presetName)
        assertEquals(params, options.params)
    }

    @Test fun transparentBitmapsSelectLosslessPngAndOpaqueBitmapsSelectJpeg() {
        val transparent = ExportImageFormatPolicy.forAlpha(hasAlpha = true)
        assertEquals("image/png", transparent.mimeType)
        assertEquals("png", transparent.fileExtension)
        assertTrue(transparent.lossless)

        val opaque = ExportImageFormatPolicy.forAlpha(hasAlpha = false)
        assertEquals("image/jpeg", opaque.mimeType)
        assertEquals("jpg", opaque.fileExtension)
        assertFalse(opaque.lossless)
    }

    @Test fun qualityIsClampedToSupportedRange() {
        assertEquals(80, ExportSettings(quality = 10).normalized().quality)
        assertEquals(100, ExportSettings(quality = 500).normalized().quality)
        assertEquals(94, ExportSettings().normalized().quality)
    }
}
