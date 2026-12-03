package ai.sakana.aura.gallery.domain.generation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GenerationMetadataParserTest {
    @Test
    fun `parses Automatic1111 parameters without retaining raw prompt`() {
        val metadata = """A portrait photo
Negative prompt: blurry
Steps: 24, Sampler: Euler a, CFG scale: 7, Seed: 123456, Model: portrait-v2"""

        val parsed = GenerationMetadataParser.parseAutomatic1111(metadata)

        assertNotNull(parsed)
        assertEquals("automatic1111", parsed?.providerId)
        assertEquals("portrait-v2", parsed?.modelId)
        assertEquals("123456", parsed?.seed)
        assertNotNull(parsed?.promptHash)
        assertNull(parsed?.prompt)
        assertEquals("UNVERIFIED", parsed?.metadataTrust)
    }

    @Test
    fun `parses ComfyUI prompt graph using allowlisted node fields`() {
        val metadata = """{"1":{"class_type":"CheckpointLoaderSimple","inputs":{"ckpt_name":"art-v3.safetensors"}},"2":{"class_type":"KSampler","inputs":{"seed":998877}},"3":{"class_type":"CLIPTextEncode","inputs":{"text":"a red lighthouse"}}}"""

        val parsed = GenerationMetadataParser.parseComfyUiPrompt(metadata)

        assertNotNull(parsed)
        assertEquals("comfyui", parsed?.providerId)
        assertEquals("art-v3.safetensors", parsed?.modelId)
        assertEquals("998877", parsed?.seed)
        assertNotNull(parsed?.promptHash)
        assertNull(parsed?.prompt)
    }

    @Test
    fun `rejects oversized malformed and unsupported metadata`() {
        assertNull(GenerationMetadataParser.parseComfyUiPrompt("{"))
        assertNull(GenerationMetadataParser.parseComfyUiPrompt("x".repeat(1_048_577)))
        assertNull(GenerationMetadataParser.parseAutomatic1111(""))
        assertFalse(GenerationMetadataParser.parseAutomatic1111("Steps: 20, Sampler: Euler") != null)
    }
}
