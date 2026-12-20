package ai.sakana.aura.gallery.data.agent

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.io.File
import java.nio.file.Files
import java.util.ArrayDeque

class ColabBridgeClientTest {
    @Test
    fun executeInpaint_postsMultipartRequestAndReturnsImageBytes() = runBlocking {
        val recorder = RecordingInterceptor(ResponseSpec(200, PNG_BYTES, "image/png"))
        val result = newClient(recorder).executeInpaint(
            baseUrl = "https://aura-example.trycloudflare.com/",
            token = "test-token",
            prompt = "Remove the person",
            imageBytes = PNG_BYTES,
            maskBytes = PNG_BYTES,
        )

        val request = recorder.requests.single()
        assertEquals("https://aura-example.trycloudflare.com/v1/edit", request.url.toString())
        assertEquals("Bearer test-token", request.header("Authorization"))
        assertTrue(request.header("Accept").orEmpty().contains("image/png"))
        assertTrue(request.body?.contentType().toString().startsWith("multipart/form-data; boundary="))
        val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        assertTrue(body.contains("name=\"prompt\""))
        assertTrue(body.contains("Remove the person"))
        assertTrue(body.contains("name=\"steps\""))
        assertTrue(body.contains("\r\n\r\n25\r\n"))
        assertTrue(body.contains("name=\"guidance_scale\""))
        assertTrue(body.contains("\r\n\r\n7.5\r\n"))
        assertTrue(body.contains("name=\"strength\""))
        assertTrue(body.contains("\r\n\r\n0.95\r\n"))
        assertTrue(body.contains("name=\"image\"; filename=\"image.png\""))
        assertTrue(body.contains("name=\"mask\"; filename=\"mask.png\""))
        assertArrayEquals(PNG_BYTES, result)
    }

    @Test
    fun executeInpaint_reportsAuthenticationValidationAndServerFailures() = runBlocking {
        assertHttpFailure(401, "Colab authentication failed")
        assertHttpFailure(403, "Colab authentication failed")
        assertHttpFailure(422, "could not validate")
        assertHttpFailure(500, "HTTP 500")
    }

    @Test
    fun checkConnection_rejectsInsecureOrNonCanonicalEndpointsBeforeConnecting() = runBlocking {
        val recorder = RecordingInterceptor(ResponseSpec(200, HEALTH_JSON, "application/json"))
        val client = newClient(recorder)
        listOf(
            "http://aura.example",
            "https://aura-example.trycloudflare.com:8443",
            "https://user:password@aura.example",
            "https://aura-example.trycloudflare.com/api",
        ).forEach { url ->
            try {
                client.checkConnection(url, "test-token")
                fail("Expected endpoint to be rejected: $url")
            } catch (error: IllegalArgumentException) {
                assertTrue(error.message.orEmpty().isNotBlank())
            }
        }
        assertTrue("Invalid endpoints must be rejected before networking", recorder.requests.isEmpty())
    }

    @Test
    fun healthAndEditRequestsNeverFollowRedirects() = runBlocking {
        val healthRecorder = RecordingInterceptor(ResponseSpec(302, "redirect".toByteArray(), "text/plain", "https://evil.example/"))
        try {
            newClient(healthRecorder).checkConnection("https://aura-example.trycloudflare.com", "test-token")
            fail("Expected health redirect to fail")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains("HTTP 302"))
        }
        assertEquals(1, healthRecorder.requests.size)
        assertEquals("Bearer test-token", healthRecorder.requests.single().header("Authorization"))

        val editRecorder = RecordingInterceptor(ResponseSpec(302, "redirect".toByteArray(), "text/plain", "https://evil.example/"))
        try {
            newClient(editRecorder).executeInpaint(
                "https://aura-example.trycloudflare.com", "test-token", "Inpaint", PNG_BYTES, PNG_BYTES,
            )
            fail("Expected edit redirect to fail")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains("HTTP 302"))
        }
        assertEquals(1, editRecorder.requests.size)
        assertEquals("Bearer test-token", editRecorder.requests.single().header("Authorization"))
    }


    @Test
    fun checkConnection_allowsLifecycleOwnerToCancelTheActiveCall() = runBlocking {
        val recorder = RecordingInterceptor(ResponseSpec(200, HEALTH_JSON, "application/json"))
        try {
            newClient(recorder).checkConnection("https://aura-example.trycloudflare.com", "test-token") { call -> call.cancel() }
            fail("Expected the lifecycle-cancelled health check to abort")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains("Canceled", ignoreCase = true))
        }
    }

    @Test
    fun checkConnection_parsesHealthPayloadAndUsesOptionalDefaults() = runBlocking {
        val recorder = RecordingInterceptor(ResponseSpec(200, HEALTH_JSON, "application/json"))
        val health = newClient(recorder).checkConnection("https://aura-example.trycloudflare.com", "test-token")
        assertEquals("sdxl-inpainting", health.model)
        assertTrue(health.modelLoaded)
        assertEquals("T4", health.gpu)
        assertEquals("Bearer test-token", recorder.requests.single().header("Authorization"))
        assertEquals("GET", recorder.requests.single().method)

        val defaultsRecorder = RecordingInterceptor(
            ResponseSpec(200, """{"status":"ok","model":7,"model_loaded":"true","gpu":null}""".toByteArray(), "application/json"),
        )
        val defaults = newClient(defaultsRecorder).checkConnection("https://aura-example.trycloudflare.com", "test-token")
        assertEquals("SDXL Inpainting", defaults.model)
        assertFalse(defaults.modelLoaded)
        assertEquals("GPU status unavailable", defaults.gpu)
    }

    @Test
    fun checkConnection_rejectsMalformedJsonAndNonOkStatus() = runBlocking {
        listOf(
            "{not-json",
            """{"status":"error","message":"ok"}""",
            """{"status":true}""",
        ).forEach { payload ->
            try {
                newClient(RecordingInterceptor(ResponseSpec(200, payload.toByteArray(), "application/json")))
                    .checkConnection("https://aura-example.trycloudflare.com", "test-token")
                fail("Expected malformed health response to be rejected")
            } catch (error: IOException) {
                assertTrue(error.message.orEmpty().isNotBlank())
            }
        }
    }

    @Test
    fun executeInpaint_rejectsNonImageResponseBytesAndUnsupportedContentType() = runBlocking {
        val invalidBody = byteArrayOf(1, 2, 3, 4)
        try {
            newClient(RecordingInterceptor(ResponseSpec(200, invalidBody, "image/png")))
                .executeInpaint("https://aura-example.trycloudflare.com", "test-token", "Inpaint", PNG_BYTES, PNG_BYTES)
            fail("Expected invalid image response to be rejected")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains("not a supported"))
        }
        try {
            newClient(RecordingInterceptor(ResponseSpec(200, PNG_BYTES, "text/html")))
                .executeInpaint("https://aura-example.trycloudflare.com", "test-token", "Inpaint", PNG_BYTES, PNG_BYTES)
            fail("Expected unsupported content type to be rejected")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains("unsupported response type"))
        }
    }

    @Test
    fun executeInpaint_validatesPromptImagesAndUploadSizeBeforeNetworking() = runBlocking {
        val recorder = RecordingInterceptor(ResponseSpec(200, PNG_BYTES, "image/png"))
        val client = newClient(recorder)
        val invalidRequests = listOf< suspend () -> Unit >(
            { client.executeInpaint("https://aura-example.trycloudflare.com", "token", " ", PNG_BYTES, PNG_BYTES) },
            { client.executeInpaint("https://aura-example.trycloudflare.com", "token", "edit", byteArrayOf(), PNG_BYTES) },
            { client.executeInpaint("https://aura-example.trycloudflare.com", "token", "edit", PNG_BYTES, byteArrayOf()) },
            { client.executeInpaint("https://aura-example.trycloudflare.com", "token", "edit", PNG_BYTES, ByteArray(ColabBridgeClient.MAX_UPLOAD_BYTES + 1)) },
        )
        invalidRequests.forEach { request ->
            try {
                request()
                fail("Expected invalid upload to be rejected")
            } catch (error: IllegalArgumentException) {
                assertTrue(error.message.orEmpty().isNotBlank())
            }
        }
        assertTrue(recorder.requests.isEmpty())
    }


    @Test
    fun executeVideoEdit_postsBoundedSpeedRampParameters() = runBlocking {
        val recorder = RecordingInterceptor(ResponseSpec(200, MP4_BYTES, "video/mp4"))
        val directory = Files.createTempDirectory("aura-colab-test-").toFile()
        val source = File(directory, "source.mp4").apply { writeBytes(MP4_BYTES) }
        val output = File(directory, "output.mp4")
        try {
            newClient(recorder).executeVideoEdit(
                baseUrl = "https://aura-example.trycloudflare.com",
                token = "test-token",
                videoFile = source,
                operation = "speed_ramp",
                maskFile = null,
                startMillis = 1_000,
                endMillis = 4_000,
                anchorMillis = 2_000,
                replacementText = "",
                outputFile = output,
                speedStart = 0.5f,
                speedEnd = 2f,
            )
            val request = recorder.requests.single()
            assertEquals("Bearer test-token", request.header("Authorization"))
            val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            assertTrue(body.contains("name=\"operation\""))
            assertTrue(body.contains("speed_ramp"))
            assertTrue(body.contains("name=\"speed_start\""))
            assertTrue(body.contains("\r\n\r\n0.5\r\n"))
            assertTrue(body.contains("name=\"speed_end\""))
            assertTrue(body.contains("\r\n\r\n2.0\r\n"))
            assertTrue(output.isFile && output.length() > 0)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun executeVideoEdit_postsSelectedAudioAndPictureInPictureFiles() = runBlocking {
        val recorder = RecordingInterceptor(
            ResponseSpec(200, MP4_BYTES, "video/mp4"),
            ResponseSpec(200, MP4_BYTES, "video/mp4"),
        )
        val directory = Files.createTempDirectory("aura-colab-test-").toFile()
        val source = File(directory, "source.mp4").apply { writeBytes(MP4_BYTES) }
        val audio = File(directory, "music.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val overlay = File(directory, "overlay.mp4").apply { writeBytes(MP4_BYTES) }
        try {
            val client = newClient(recorder)
            client.executeVideoEdit(
                baseUrl = "https://aura-example.trycloudflare.com",
                token = "test-token",
                videoFile = source,
                operation = "audio_replace",
                maskFile = null,
                startMillis = 0,
                endMillis = 5_000,
                anchorMillis = 0,
                replacementText = "",
                outputFile = File(directory, "audio-output.mp4"),
                audioFile = audio,
            )
            client.executeVideoEdit(
                baseUrl = "https://aura-example.trycloudflare.com",
                token = "test-token",
                videoFile = source,
                operation = "pip_overlay",
                maskFile = null,
                startMillis = 1_000,
                endMillis = 4_000,
                anchorMillis = 1_000,
                replacementText = "",
                outputFile = File(directory, "pip-output.mp4"),
                overlayFile = overlay,
                overlayPosition = "top_left",
                overlaySize = 0.4f,
            )
            val audioBody = Buffer().also { recorder.requests[0].body!!.writeTo(it) }.readUtf8()
            assertTrue(audioBody.contains("name=\"audio_track\"; filename=\"music.m4a\""))
            assertTrue(audioBody.contains("audio_replace"))
            val pipBody = Buffer().also { recorder.requests[1].body!!.writeTo(it) }.readUtf8()
            assertTrue(pipBody.contains("name=\"overlay_clip\"; filename=\"overlay.mp4\""))
            assertTrue(pipBody.contains("name=\"overlay_position\""))
            assertTrue(pipBody.contains("top_left"))
            assertTrue(pipBody.contains("name=\"overlay_size\""))
            assertTrue(pipBody.contains("\r\n\r\n0.4\r\n"))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun executeVideoEditRejectsOversizedPipOrInvalidSpeedBeforeNetworking() = runBlocking {
        val recorder = RecordingInterceptor(ResponseSpec(200, MP4_BYTES, "video/mp4"))
        val directory = Files.createTempDirectory("aura-colab-test-").toFile()
        val source = File(directory, "source.mp4").apply { writeBytes(MP4_BYTES) }
        val overlay = File(directory, "overlay.mp4").apply { writeBytes(MP4_BYTES) }
        try {
            val client = newClient(recorder)
            val output = File(directory, "output.mp4")
            try {
                client.executeVideoEdit(
                    baseUrl = "https://aura-example.trycloudflare.com",
                    token = "test-token", videoFile = source, operation = "speed_ramp",
                    maskFile = null, startMillis = 0, endMillis = 1000, anchorMillis = 0,
                    replacementText = "", outputFile = output, speedStart = Float.NaN,
                )
                fail("Expected non-finite speed to fail")
            } catch (error: IllegalArgumentException) {
                assertTrue(error.message.orEmpty().contains("Speed ramp"))
            }
            try {
                client.executeVideoEdit(
                    baseUrl = "https://aura-example.trycloudflare.com",
                    token = "test-token", videoFile = source, operation = "pip_overlay",
                    maskFile = null, startMillis = 0, endMillis = 1000, anchorMillis = 0,
                    replacementText = "", outputFile = output, overlayFile = overlay,
                    overlayPosition = "center",
                )
                fail("Expected invalid PiP position to fail")
            } catch (error: IllegalArgumentException) {
                assertTrue(error.message.orEmpty().contains("picture-in-picture"))
            }
            assertTrue(recorder.requests.isEmpty())
        } finally {
            directory.deleteRecursively()
        }
    }

    private suspend fun assertHttpFailure(status: Int, expectedMessage: String) {
        val recorder = RecordingInterceptor(ResponseSpec(status, "invalid request".toByteArray(), "text/plain"))
        try {
            newClient(recorder).executeInpaint(
                "https://aura-example.trycloudflare.com", "test-token", "Inpaint", PNG_BYTES, PNG_BYTES,
            )
            fail("Expected HTTP $status to fail")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains(expectedMessage))
            assertTrue(error.message.orEmpty().contains("invalid request"))
        }
    }

    private fun newClient(recorder: RecordingInterceptor): ColabBridgeClient =
        ColabBridgeClient(OkHttpClient.Builder().addInterceptor(recorder).followRedirects(false).followSslRedirects(false).build())

    private data class ResponseSpec(
        val code: Int,
        val bytes: ByteArray,
        val contentType: String,
        val location: String? = null,
    )

    private class RecordingInterceptor(vararg responses: ResponseSpec) : Interceptor {
        private val queuedResponses = ArrayDeque(responses.toList())
        val requests = mutableListOf<Request>()

        @Synchronized
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            requests += request
            if (queuedResponses.isEmpty()) throw IOException("No fake response was queued for ${request.url}")
            val spec = queuedResponses.removeFirst()
            val response = Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(spec.code)
                .message("fake response")
                .header("Content-Type", spec.contentType)
                .body(spec.bytes.toResponseBody(spec.contentType.toMediaTypeOrNull()))
            spec.location?.let { response.header("Location", it) }
            return response.build()
        }
    }

    companion object {
        private val PNG_BYTES = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        )
        private val MP4_BYTES = byteArrayOf(0, 0, 0, 24, 0x66, 0x74, 0x79, 0x70)
        private val HEALTH_JSON = "{\"status\":\"ok\",\"model\":\"sdxl-inpainting\",\"model_loaded\":true,\"gpu\":\"T4\"}".toByteArray()
    }
}
