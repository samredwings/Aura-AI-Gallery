package ai.sakana.aura.gallery.data

import ai.sakana.aura.gallery.data.generation.PngGenerationMetadataReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PngGenerationMetadataReaderTest {
    @Test
    fun `reads Automatic1111 parameters from PNG text chunks`() {
        val png = pngTextChunk("parameters", "portrait\nNegative prompt: blur\nSteps: 20, Sampler: Euler, Seed: 44, Model: test-model")

        val result = PngGenerationMetadataReader().read(ByteArrayInputStream(png))

        assertEquals("automatic1111", result?.providerId)
        assertEquals("test-model", result?.modelId)
        assertEquals("44", result?.seed)
    }

    @Test
    fun `reads ComfyUI prompt metadata and does not inspect bytes after image data`() {
        val graph = """{"1":{"class_type":"KSampler","inputs":{"seed":9}}}"""
        val png = pngTextChunk("prompt", graph) + chunk("IDAT", ByteArray(20) { 7 }) +
            chunk("tEXt", "parameters\u0000Steps: 20, Seed: 1".toByteArray())

        val result = PngGenerationMetadataReader().read(ByteArrayInputStream(png))

        assertEquals("comfyui", result?.providerId)
        assertEquals("9", result?.seed)
    }

    @Test
    fun `ignores unsupported and malformed png payloads`() {
        assertNull(PngGenerationMetadataReader().read(ByteArrayInputStream(byteArrayOf(1, 2, 3))))
        assertNull(PngGenerationMetadataReader().read(ByteArrayInputStream(pngTextChunk("Description", "nothing useful"))))
    }

    private fun pngTextChunk(keyword: String, text: String): ByteArray =
        PNG_SIGNATURE + chunk("tEXt", (keyword + "\u0000" + text).toByteArray(StandardCharsets.ISO_8859_1)) + chunk("IEND", byteArrayOf())

    private fun chunk(type: String, bytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            data.writeInt(bytes.size)
            data.write(type.toByteArray(StandardCharsets.US_ASCII))
            data.write(bytes)
            data.writeInt(0)
        }
        return output.toByteArray()
    }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
    }
}
