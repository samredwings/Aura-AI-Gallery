package ai.sakana.aura.gallery.domain.provider

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HuggingFaceImageRulesTest {
    @Test
    fun `accepts standard model repository identifiers`() {
        assertTrue(HuggingFaceImageRules.isValidModelId("black-forest-labs/FLUX.1-dev"))
        assertTrue(HuggingFaceImageRules.isValidModelId("Qwen/Qwen-Image"))
    }

    @Test
    fun `rejects host paths and malformed model identifiers`() {
        listOf("https://huggingface.co/model", "owner", "../owner/model", "owner/../model", "owner/model?x=1", "owner/model/path", "").forEach {
            assertFalse("Expected invalid model ID: $it", HuggingFaceImageRules.isValidModelId(it))
        }
    }

    @Test
    fun `requires valid token shape without accepting whitespace`() {
        assertTrue(HuggingFaceImageRules.isValidToken("hf_1234567890abcdef"))
        assertFalse(HuggingFaceImageRules.isValidToken("1234567890abcdef"))
        assertFalse(HuggingFaceImageRules.isValidToken("hf_short"))
        assertFalse(HuggingFaceImageRules.isValidToken("hf_1234567890 abc"))
    }

    @Test
    fun `accepts only supported image response types`() {
        assertTrue(HuggingFaceImageRules.isSupportedImageMimeType("image/png"))
        assertTrue(HuggingFaceImageRules.isSupportedImageMimeType("image/jpeg; charset=binary"))
        assertTrue(HuggingFaceImageRules.isSupportedImageMimeType("image/webp"))
        assertFalse(HuggingFaceImageRules.isSupportedImageMimeType("application/json"))
        assertFalse(HuggingFaceImageRules.isSupportedImageMimeType("text/html"))
        assertFalse(HuggingFaceImageRules.isSupportedImageMimeType(null))
    }

    @Test
    fun `validates generation limits before making a request`() {
        assertNull(HuggingFaceImageRules.validate(
            modelId = "black-forest-labs/FLUX.1-dev",
            prompt = "A quiet mountain lake at dawn",
            negativePrompt = "blurry",
            width = 768,
            height = 768,
            steps = 28,
            guidanceScale = 3.5f,
        ))
        assertTrue(HuggingFaceImageRules.validate("bad", "prompt", "", 768, 768, 28, 3.5f) != null)
        assertTrue(HuggingFaceImageRules.validate("owner/model", "", "", 768, 768, 28, 3.5f) != null)
        assertTrue(HuggingFaceImageRules.validate("owner/model", "prompt", "", 500, 768, 28, 3.5f) != null)
        assertTrue(HuggingFaceImageRules.validate("owner/model", "prompt", "", 1536, 1536, 28, 3.5f) != null)
        assertTrue(HuggingFaceImageRules.validate("owner/model", "prompt", "", 768, 768, 0, 3.5f) != null)
        assertTrue(HuggingFaceImageRules.validate("owner/model", "prompt", "", 768, 768, 28, Float.NaN) != null)
    }
}
