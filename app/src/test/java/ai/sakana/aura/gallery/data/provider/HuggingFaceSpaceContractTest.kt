package ai.sakana.aura.gallery.data.provider

import org.json.JSONArray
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
    fun exactPublicSpaceHostsReceiveTheHuggingFaceIngressCredential() {
        val token = "hf_test_token_123"
        assertEquals(
            "Bearer $token",
            HuggingFaceSpaceContract.authorizationHeader(HuggingFaceSpaceTargets.QWEN_FLUX.host, token),
        )
        assertEquals(
            "Bearer $token",
            HuggingFaceSpaceContract.authorizationHeader(
                HuggingFaceSpaceTargets.NOCT_Q.host,
                token,
                HuggingFaceSpaceTargets.NOCT_Q.host,
            ),
        )
        assertNull(HuggingFaceSpaceContract.authorizationHeader("huggingface.co", token))
        assertNull(HuggingFaceSpaceContract.authorizationHeader("evil.hf.space", token))
        assertNull(
            HuggingFaceSpaceContract.authorizationHeader(
                "${HuggingFaceSpaceTargets.NOCT_Q.host}.attacker.example",
                token,
                HuggingFaceSpaceTargets.NOCT_Q.host,
            ),
        )
        assertNull(HuggingFaceSpaceContract.authorizationHeader(HuggingFaceSpaceTargets.QWEN_FLUX.host, null))
    }

    @Test
    fun eachSpaceHasItsOwnReviewedHubRevisionPin() {
        assertEquals("22aafb5a91b1bb4e880fe989c791744942604873", HuggingFaceSpaceTargets.QWEN_FLUX.expectedRevision)
        assertEquals("89a6f0e118d901b93176f4db39b36045efe8210f", HuggingFaceSpaceTargets.NOCT_Q.expectedRevision)
        assertEquals("run_qwen_and_flux", HuggingFaceSpaceContract.QWEN_ENDPOINT)
        assertEquals("generate", HuggingFaceSpaceContract.NOCT_Q_ENDPOINT)
    }

    @Test
    fun parsesTheLiveNoctQSixInputGenerateContract() {
        val contract = HuggingFaceSpaceContract.fromInfo(noctInfo())

        assertEquals("generate", contract.endpoint)
        assertEquals(
            listOf("prompt", "reference", "steps", "seed", "width", "height"),
            contract.parameters.map { it.name },
        )
        assertEquals(listOf(0), contract.imageOutputIndexes)
        assertEquals(listOf("Image"), contract.outputs.map { it.componentType })
        assertEquals(SpaceParameterKind.PROMPT, contract.parameters[0].kind)
        assertEquals(SpaceParameterKind.IMAGE, contract.parameters[1].kind)
        assertTrue(contract.parameters[1].hasDefault)
        assertEquals(25, contract.parameters[2].defaultValue)
        assertEquals(0, contract.parameters[3].defaultValue)
        assertEquals(1024, contract.parameters[4].defaultValue)
        assertEquals(1024, contract.parameters[5].defaultValue)
        assertFalse(contract.parameters.any { it.name == "negative_prompt" || it.name == "guidance" || it.name == "size" })
    }

    @Test
    fun validatesNoctQConfigInputAndOutputOrderAgainstItsPublishedInfo() {
        val contract = HuggingFaceSpaceContract.fromInfo(noctInfo())
        HuggingFaceSpaceContract.validateConfig(noctConfig(), HuggingFaceSpaceTargets.NOCT_Q.spaceId, contract)
    }

    @Test
    fun rejectsNoctQSpaceIdentityAndInputOrderDrift() {
        val contract = HuggingFaceSpaceContract.fromInfo(noctInfo())
        val wrongIdentity = JSONObject(noctConfig().toString()).put("space_id", "someone/else")
        org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            HuggingFaceSpaceContract.validateConfig(wrongIdentity, HuggingFaceSpaceTargets.NOCT_Q.spaceId, contract)
        }

        val reordered = noctConfig()
        val inputs = reordered.getJSONArray("dependencies").getJSONObject(0).getJSONArray("inputs")
        inputs.put(0, inputs.getInt(1))
        inputs.put(1, 1)
        org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            HuggingFaceSpaceContract.validateConfig(reordered, HuggingFaceSpaceTargets.NOCT_Q.spaceId, contract)
        }
    }

    @Test
    fun parsesQwenPrivateConfigDependencyWithAllTwentyFourOrderedInputs() {
        val contract = HuggingFaceSpaceContract.fromQwenConfig(qwenConfig(), HuggingFaceSpaceTargets.QWEN_FLUX.spaceId)

        assertEquals("run_qwen_and_flux", contract.endpoint)
        assertEquals(24, contract.parameters.size)
        assertEquals(listOf(0, 1), contract.imageOutputIndexes)
        assertEquals(listOf("gallery", "gallery", "slider", "slider"), contract.outputs.map { it.componentType })
        assertEquals("consent", contract.parameters[22].name)
        assertEquals(false, contract.parameters[22].defaultValue)
        assertEquals("image_1", contract.parameters[0].name)
        assertEquals("image_2", contract.parameters[1].name)
        assertEquals("image_3", contract.parameters[2].name)
        assertEquals("prompt", contract.parameters[3].name)
        assertTrue(contract.requirePrivateEndpoint)
    }

    @Test
    fun rejectsQwenConsentLabelOrPrivateQueueContractDrift() {
        org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            HuggingFaceSpaceContract.fromQwenConfig(
                qwenConfig(consentLabel = "I agree"),
                HuggingFaceSpaceTargets.QWEN_FLUX.spaceId,
            )
        }
        val nonPrivate = qwenConfig().apply {
            getJSONArray("dependencies").getJSONObject(0).put("api_visibility", "public")
        }
        org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            HuggingFaceSpaceContract.fromQwenConfig(nonPrivate, HuggingFaceSpaceTargets.QWEN_FLUX.spaceId)
        }
    }

    @Test
    fun resultDownloadsAreLimitedToEachExactHttpsSpaceOrigin() {
        assertTrue(
            HuggingFaceSpaceContract.isTrustedResultUrl(
                "${HuggingFaceSpaceTargets.QWEN_FLUX.baseUrl}/gradio_api/file=/tmp/image.png",
                HuggingFaceSpaceTargets.QWEN_FLUX.host,
            ),
        )
        assertTrue(
            HuggingFaceSpaceContract.isTrustedResultUrl(
                "${HuggingFaceSpaceTargets.NOCT_Q.baseUrl}/gradio_api/file=/tmp/image.png",
                HuggingFaceSpaceTargets.NOCT_Q.host,
            ),
        )
        assertFalse(
            HuggingFaceSpaceContract.isTrustedResultUrl(
                "http://${HuggingFaceSpaceTargets.QWEN_FLUX.host}/image.png",
                HuggingFaceSpaceTargets.QWEN_FLUX.host,
            ),
        )
        assertFalse(HuggingFaceSpaceContract.isTrustedResultUrl("https://attacker.example/image.png", HuggingFaceSpaceTargets.QWEN_FLUX.host))
        assertFalse(
            HuggingFaceSpaceContract.isTrustedResultUrl(
                "https://${HuggingFaceSpaceTargets.NOCT_Q.host}.attacker.example/image.png",
                HuggingFaceSpaceTargets.NOCT_Q.host,
            ),
        )
        assertFalse(
            HuggingFaceSpaceContract.isTrustedResultUrl(
                "https://user:password@${HuggingFaceSpaceTargets.NOCT_Q.host}/image.png",
                HuggingFaceSpaceTargets.NOCT_Q.host,
            ),
        )
    }

    @Test
    fun rejectsMalformedGradioNames() {
        assertTrue(HuggingFaceSpaceContract.isValidEndpointName("generate"))
        assertTrue(HuggingFaceSpaceContract.isValidEndpointName("run_qwen_and_flux"))
        assertFalse(HuggingFaceSpaceContract.isValidEndpointName("../generate"))
        assertFalse(HuggingFaceSpaceContract.isValidEndpointName("generate/other"))
        assertTrue(HuggingFaceSpaceContract.isValidParameterName("negative_prompt"))
        assertFalse(HuggingFaceSpaceContract.isValidParameterName("image/path"))
        assertFalse(HuggingFaceSpaceContract.isValidParameterName("1prompt"))
    }

    private fun noctInfo() = JSONObject(
        """
        {
          "named_endpoints": {
            "/generate": {
              "parameters": [
                {"label":"Prompt","parameter_name":"prompt","parameter_has_default":false,"parameter_default":null,"component":"Textbox","type":{"type":"string"}},
                {"label":"Reference photo (optional)","parameter_name":"reference","parameter_has_default":true,"parameter_default":null,"component":"Image","type":{"type":"object"}},
                {"label":"Steps","parameter_name":"steps","parameter_has_default":true,"parameter_default":25,"component":"Slider","type":{"type":"number"}},
                {"label":"Seed (0 = random)","parameter_name":"seed","parameter_has_default":true,"parameter_default":0,"component":"Number","type":{"type":"integer"}},
                {"label":"Width","parameter_name":"width","parameter_has_default":true,"parameter_default":1024,"component":"Slider","type":{"type":"number"}},
                {"label":"Height","parameter_name":"height","parameter_has_default":true,"parameter_default":1024,"component":"Slider","type":{"type":"number"}}
              ],
              "returns": [
                {"label":"Result","component":"Image","type":{"type":"object"}}
              ]
            }
          }
        }
        """.trimIndent(),
    )

    private fun noctConfig(): JSONObject {
        val labels = listOf(
            "Prompt",
            "Reference photo (optional)",
            "Steps",
            "Seed (0 = random)",
            "Width",
            "Height",
            "Result",
        )
        val types = listOf("textbox", "image", "slider", "number", "slider", "slider", "image")
        val components = JSONArray()
        labels.indices.forEach { index ->
            components.put(
                JSONObject()
                    .put("id", index + 1)
                    .put("type", types[index])
                    .put("props", JSONObject().put("label", labels[index]).put("value", JSONObject.NULL)),
            )
        }
        val inputs = JSONArray()
        (1..6).forEach(inputs::put)
        val dependency = JSONObject()
            .put("api_name", "generate")
            .put("queue", true)
            .put("inputs", inputs)
            .put("outputs", JSONArray().put(7))
        return JSONObject()
            .put("space_id", HuggingFaceSpaceTargets.NOCT_Q.spaceId)
            .put("api_prefix", "/gradio_api")
            .put("components", components)
            .put("dependencies", JSONArray().put(dependency))
    }

    private fun qwenConfig(consentLabel: String = "I am 18+ and will use only images of consenting adults"): JSONObject {
        val types = listOf(
            "image", "image", "image", "textbox", "slider", "checkbox",
            "slider", "checkbox", "slider", "slider", "slider", "slider",
            "radio", "radio", "radio", "checkbox", "checkbox", "slider",
            "radio", "slider", "slider", "radio", "checkbox", "textbox",
        )
        val labels = listOf(
            "Image 1", "Image 2 (optional)", "Image 3 (optional)", "Prompt 🪄",
            "Qwen Seed", "Randomize Qwen seed", "FLUX seed", "Randomize FLUX seed",
            "Qwen Guidance", "Qwen Steps", "FLUX Guidance", "FLUX Steps",
            "Output Size", "Target pixel (Megapixels)", "Output Format",
            "Duplicate image 1", "Run FLUX", "GPU duration (seconds)",
            "Generation speed", "Width", "Height", "Resolution", consentLabel, "Custom MP",
        )
        val defaults: List<Any?> = listOf(
            JSONObject.NULL, JSONObject.NULL, JSONObject.NULL, "",
            0, true, 439582224, false, 1.0, 4, 1.0, 4,
            "Default", "1.57 MP", "PNG", true, true, 30, "xlarge",
            256, 256, "720×1280 (9:16)", false, "",
        )
        val components = JSONArray()
        labels.indices.forEach { index ->
            components.put(
                JSONObject()
                    .put("id", index + 1)
                    .put("type", types[index])
                    .put("props", JSONObject().put("label", labels[index]).put("value", defaults[index])),
            )
        }
        val outputLabels = listOf("Result", "FLUX Result", "Qwen Seed", "FLUX seed")
        val outputTypes = listOf("gallery", "gallery", "slider", "slider")
        outputLabels.indices.forEach { index ->
            components.put(
                JSONObject()
                    .put("id", 25 + index)
                    .put("type", outputTypes[index])
                    .put("props", JSONObject().put("label", outputLabels[index]).put("value", JSONObject.NULL)),
            )
        }
        val inputs = JSONArray()
        (1..24).forEach(inputs::put)
        val outputs = JSONArray()
        (25..28).forEach(outputs::put)
        val dependency = JSONObject()
            .put("api_name", "run_qwen_and_flux")
            .put("api_visibility", "private")
            .put("queue", true)
            .put("backend_fn", true)
            .put("inputs", inputs)
            .put("outputs", outputs)
        return JSONObject()
            .put("space_id", HuggingFaceSpaceTargets.QWEN_FLUX.spaceId)
            .put("api_prefix", "/gradio_api")
            .put("components", components)
            .put("dependencies", JSONArray().put(dependency))
    }
}
