package ai.sakana.aura.gallery.data.provider

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HuggingFaceSpaceContractTest {
    @Test
    fun configuredSpaceHostsHaveIsolatedBearerCredentials() {
        assertEquals(
            "Bearer hf_test_token_123",
            HuggingFaceSpaceContract.authorizationHeader(
                HuggingFaceSpaceTargets.QWEN_FLUX.host,
                "hf_test_token_123",
            ),
        )
        assertEquals(
            "Bearer hf_test_token_123",
            HuggingFaceSpaceContract.authorizationHeader(
                HuggingFaceSpaceTargets.NOCT_Q.host,
                "hf_test_token_123",
                HuggingFaceSpaceTargets.NOCT_Q.host,
            ),
        )
        assertNull(HuggingFaceSpaceContract.authorizationHeader("huggingface.co", "hf_test_token_123"))
        assertNull(HuggingFaceSpaceContract.authorizationHeader("evil.hf.space", "hf_test_token_123"))
        assertNull(HuggingFaceSpaceContract.authorizationHeader(
            "${HuggingFaceSpaceTargets.NOCT_Q.host}.attacker.example",
            "hf_test_token_123",
            HuggingFaceSpaceTargets.NOCT_Q.host,
        ))
        assertNull(HuggingFaceSpaceContract.authorizationHeader(HuggingFaceSpaceContract.SPACE_HOST, null))
    }

    @Test
    fun resultDownloadsAreLimitedToTheExactConfiguredHttpsOrigin() {
        assertTrue(HuggingFaceSpaceContract.isTrustedResultUrl(
            "${HuggingFaceSpaceContract.BASE_URL}/gradio_api/file=/tmp/image.png"
        ))
        assertTrue(HuggingFaceSpaceContract.isTrustedResultUrl(
            "${HuggingFaceSpaceTargets.NOCT_Q.baseUrl}/gradio_api/file=/tmp/image.png",
            HuggingFaceSpaceTargets.NOCT_Q.host,
        ))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl(
            "http://${HuggingFaceSpaceContract.SPACE_HOST}/image.png"
        ))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl("https://attacker.example/image.png"))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl(
            "https://${HuggingFaceSpaceTargets.NOCT_Q.host}.attacker.example/image.png",
            HuggingFaceSpaceTargets.NOCT_Q.host,
        ))
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl(
            "https://user:password@${HuggingFaceSpaceTargets.NOCT_Q.host}/image.png",
            HuggingFaceSpaceTargets.NOCT_Q.host,
        ))
    }

    @Test
    fun parsesNoctQGenerateEndpointWithOptionalReferenceAndDefaultSettings() {
        val info = JSONObject(
            """
            {
              "named_endpoints": {
                "/generate": {
                  "parameters": [
                    {"parameter_name":"prompt","component":"Textbox","type":{"type":"string"}},
                    {"parameter_name":"negative_prompt","component":"Textbox","type":{"type":"string"},"parameter_has_default":true,"parameter_default":"model default"},
                    {"parameter_name":"size","component":"Dropdown","type":{"type":"string"},"parameter_has_default":true,"parameter_default":"Square · 1024 × 1024"},
                    {"parameter_name":"steps","component":"Slider","type":{"type":"number"},"parameter_has_default":true,"parameter_default":25},
                    {"parameter_name":"guidance","component":"Slider","type":{"type":"number"},"parameter_has_default":true,"parameter_default":3.0},
                    {"parameter_name":"seed","component":"Number","type":{"type":"number"},"parameter_has_default":true,"parameter_default":42},
                    {"parameter_name":"randomize_seed","component":"Checkbox","type":{"type":"boolean"},"parameter_has_default":true,"parameter_default":true},
                    {"parameter_name":"reference","component":"Image","type":{"type":"filepath"},"parameter_has_default":true,"parameter_default":null}
                  ],
                  "returns": [
                    {"component":"Image","type":{"type":"filepath"}},
                    {"component":"File","type":{"type":"filepath"}},
                    {"component":"Number","type":{"type":"number"}},
                    {"component":"Textbox","type":{"type":"string"}}
                  ]
                }
              }
            }
            """.trimIndent(),
        )
        val contract = HuggingFaceSpaceContract.fromInfo(info)
        assertEquals("generate", contract.endpoint)
        assertTrue(contract.parameters.any {
            it.name == "reference" && it.kind == SpaceParameterKind.IMAGE && it.hasDefault
        })
        assertTrue(contract.parameters.any {
            it.name == "negative_prompt" && it.kind == SpaceParameterKind.DEFAULT && it.hasDefault
        })
        assertEquals(listOf(0), contract.imageOutputIndexes)
        assertFalse(HuggingFaceSpaceTargets.NOCT_Q.requiresReferenceImage)
        assertEquals(4_000, HuggingFaceSpaceTargets.NOCT_Q.maxPromptChars)
    }

    @Test
    fun rejectsMalformedEndpointsAndParameterNames() {
        assertTrue(HuggingFaceSpaceContract.isValidEndpointName("generate"))
        assertTrue(HuggingFaceSpaceContract.isValidEndpointName("qwen_edit_2"))
        assertFalse(HuggingFaceSpaceContract.isValidEndpointName("../generate"))
        assertFalse(HuggingFaceSpaceContract.isValidEndpointName("generate/other"))
        assertTrue(HuggingFaceSpaceContract.isValidParameterName("negative_prompt"))
        assertTrue(HuggingFaceSpaceContract.isValidParameterName("reference"))
        assertFalse(HuggingFaceSpaceContract.isValidParameterName("image/path"))
        assertFalse(HuggingFaceSpaceContract.isValidParameterName("1prompt"))
    }

    @Test
    fun identifiesImageAndPromptControlsWithoutConfusingOtherInputs() {
        assertTrue(HuggingFaceSpaceContract.isImageInput("Image", "filepath", "Reference image", "reference"))
        assertTrue(HuggingFaceSpaceContract.isImageInput("ImageEditor", "object", "Input", "source"))
        assertFalse(HuggingFaceSpaceContract.isImageInput("File", "filepath", "Audio file", "audio"))
        assertTrue(HuggingFaceSpaceContract.isPromptInput("Textbox", "string", "Describe your image", "prompt"))
        assertFalse(HuggingFaceSpaceContract.isPromptInput("Dropdown", "string", "Canvas", "size"))
    }
}
