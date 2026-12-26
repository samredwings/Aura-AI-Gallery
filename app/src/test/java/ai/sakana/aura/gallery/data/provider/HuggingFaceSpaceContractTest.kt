package ai.sakana.aura.gallery.data.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HuggingFaceSpaceContractTest {
    @Test
    fun acceptsOnlyTheConfiguredSpaceHostForCredentials() {
        assertEquals(
            "Bearer hf_test_token_123",
            HuggingFaceSpaceContract.authorizationHeader(
                HuggingFaceSpaceContract.SPACE_HOST,
                "hf_test_token_123",
            ),
        )
        assertNull(HuggingFaceSpaceContract.authorizationHeader("huggingface.co", "hf_test_token_123"))
        assertNull(HuggingFaceSpaceContract.authorizationHeader("evil.hf.space", "hf_test_token_123"))
        assertNull(HuggingFaceSpaceContract.authorizationHeader(
            "\${HuggingFaceSpaceContract.SPACE_HOST}.attacker.example",
            "hf_test_token_123",
        ))
        assertNull(HuggingFaceSpaceContract.authorizationHeader(HuggingFaceSpaceContract.SPACE_HOST, null))
    }

    @Test
    fun acceptsOnlyTheExactHttpsSpaceOriginForResultImages() {
        assertTrue(HuggingFaceSpaceContract.isTrustedResultUrl(
            "\${HuggingFaceSpaceContract.BASE_URL}/gradio_api/file=/tmp/image.png"
        ))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl(
            "http://\${HuggingFaceSpaceContract.SPACE_HOST}/image.png"
        ))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl("https://attacker.example/image.png"))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl(
            "https://\${HuggingFaceSpaceContract.SPACE_HOST}.attacker.example/image.png"
        ))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl(
            "https://user:password@\${HuggingFaceSpaceContract.SPACE_HOST}/image.png"
        ))
    }

    @Test
    fun validatesApiEndpointAndParameterIdentifiersBeforeBuildingRequests() {
        assertTrue(HuggingFaceSpaceContract.isValidEndpointName("edit"))
        assertTrue(HuggingFaceSpaceContract.isValidEndpointName("qwen_edit_2"))
        assertFalse(HuggingFaceSpaceContract.isValidEndpointName("../edit"))
        assertFalse(HuggingFaceSpaceContract.isValidEndpointName("edit/other"))
        assertTrue(HuggingFaceSpaceContract.isValidParameterName("prompt"))
        assertTrue(HuggingFaceSpaceContract.isValidParameterName("input_image_1"))
        assertFalse(HuggingFaceSpaceContract.isValidParameterName("image/path"))
        assertFalse(HuggingFaceSpaceContract.isValidParameterName("1prompt"))
    }

    @Test
    fun identifiesImageAndPromptControlsWithoutConfusingArbitraryFiles() {
        assertTrue(HuggingFaceSpaceContract.isImageInput("Image", "object", "Image", "image"))
        assertTrue(HuggingFaceSpaceContract.isImageInput("ImageEditor", "object", "Input", "source"))
        assertFalse(HuggingFaceSpaceContract.isImageInput("File", "filepath", "Audio file", "audio"))
        assertTrue(HuggingFaceSpaceContract.isPromptInput("Textbox", "string", "Edit prompt", "prompt"))
        assertTrue(HuggingFaceSpaceContract.isPromptInput("Textbox", "string", "Instruction", "instruction"))
        assertFalse(HuggingFaceSpaceContract.isPromptInput("Dropdown", "string", "Model", "model"))
    }
}
