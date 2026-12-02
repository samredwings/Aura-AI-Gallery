package ai.sakana.aura.gallery.data.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class ColabBridgeClientTest {

    @Test
    fun executeInpaint_postsMultipartRequestAndReturnsImageBytes() = runBlocking {
        val resultBytes = PNG_BYTES

        val connection = FakeHttpURLConnection(
            responseCodeValue = HttpURLConnection.HTTP_OK,
            responseBytes = resultBytes,
            responseContentType = "image/png",
        )

        var requestedUrl: URL? = null

        val client = ColabBridgeClient { url ->
            requestedUrl = url
            connection
        }

        val result = client.executeInpaint(
            baseUrl = "https://aura.example/",
            token = "test-token",
            prompt = "Remove the person",
            imageBytes = PNG_BYTES,
            maskBytes = PNG_BYTES,
        )

        assertEquals("https://aura.example/v1/edit", requestedUrl?.toString())
        assertEquals("Bearer test-token", connection.getRequestProperty("Authorization"))
        assertTrue(
            connection.getRequestProperty("Content-Type")
                .startsWith("multipart/form-data; boundary=")
        )
        assertEquals(ColabBridgeClient.CONNECT_TIMEOUT_MS, connection.connectTimeout)
        assertEquals(ColabBridgeClient.READ_TIMEOUT_MS, connection.readTimeout)

        val body = connection.requestBody.toString(Charsets.UTF_8)

        assertTrue(body.contains("name=\"prompt\""))
        assertTrue(body.contains("Remove the person"))

        assertTrue(body.contains("name=\"steps\""))
        assertTrue(body.contains("\r\n\r\n25\r\n"))

        assertTrue(body.contains("name=\"guidance_scale\""))
        assertTrue(!body.contains("name=\"guidance\""))
        assertTrue(body.contains("\r\n\r\n7.5\r\n"))

        assertTrue(body.contains("name=\"strength\""))
        assertTrue(body.contains("\r\n\r\n0.95\r\n"))

        assertTrue(body.contains("name=\"image\"; filename=\"image.png\""))
        assertTrue(body.contains("name=\"mask\"; filename=\"mask.png\""))

        assertArrayEquals(resultBytes, result)
        assertTrue(connection.disconnected)
    }

    @Test
    fun executeInpaint_reportsAuthenticationFailure() = runBlocking {
        assertHttpFailure(
            HttpURLConnection.HTTP_UNAUTHORIZED,
            "Colab authentication failed"
        )

        assertHttpFailure(
            HttpURLConnection.HTTP_FORBIDDEN,
            "Colab authentication failed"
        )
    }

    @Test
    fun executeInpaint_reportsValidationFailure() = runBlocking {
        assertHttpFailure(
            422,
            "could not validate"
        )
    }

    @Test
    fun executeInpaint_reportsOtherHttpFailures() = runBlocking {
        assertHttpFailure(
            HttpURLConnection.HTTP_INTERNAL_ERROR,
            "HTTP 500"
        )
    }

    @Test
    fun checkConnection_rejectsInsecureOrNonCanonicalEndpointsBeforeConnecting() = runBlocking {
        val rejectedUrls = listOf(
            "http://aura.example",
            "https://aura.example:8443",
            "https://user:password@aura.example",
            "https://aura.example/api",
        )

        rejectedUrls.forEach { url ->
            var connectionRequested = false
            try {
                ColabBridgeClient {
                    connectionRequested = true
                    FakeHttpURLConnection(responseCodeValue = HttpURLConnection.HTTP_OK)
                }.checkConnection(url, "test-token")
                fail("Expected endpoint to be rejected: $url")
            } catch (error: IllegalArgumentException) {
                assertTrue(error.message.orEmpty().isNotBlank())
            }
            assertTrue("Connection factory must not run for $url", !connectionRequested)
        }
    }

    @Test
    fun checkConnection_doesNotFollowRedirects() = runBlocking {
        val connection = FakeHttpURLConnection(responseCodeValue = HttpURLConnection.HTTP_MOVED_TEMP)

        try {
            ColabBridgeClient { connection }
                .checkConnection("https://aura.example", "test-token")
            fail("Expected the redirect response to be rejected")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains("HTTP 302"))
        }

        assertTrue("Credentials must never be forwarded to a redirect target", !connection.instanceFollowRedirects)
        assertTrue(connection.disconnected)
    }

    @Test
    fun executeInpaint_doesNotFollowRedirects() = runBlocking {
        val connection = FakeHttpURLConnection(responseCodeValue = HttpURLConnection.HTTP_MOVED_TEMP)

        try {
            ColabBridgeClient { connection }.executeInpaint(
                baseUrl = "https://aura.example",
                token = "test-token",
                prompt = "Inpaint",
                imageBytes = PNG_BYTES,
                maskBytes = PNG_BYTES,
            )
            fail("Expected the redirect response to be rejected")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains("HTTP 302"))
        }

        assertTrue("Credentials and image bytes must never be forwarded to a redirect target", !connection.instanceFollowRedirects)
        assertTrue(connection.disconnected)
    }

    @Test
    fun checkConnection_parsesHealthPayload() = runBlocking {
        val json = "{\"status\":\"ok\",\"model\":\"sdxl-inpainting\",\"model_loaded\":true,\"gpu\":\"T4\"}"
        val connection = FakeHttpURLConnection(
            responseCodeValue = HttpURLConnection.HTTP_OK,
            responseBytes = json.toByteArray(Charsets.UTF_8),
            responseContentType = "application/json",
        )
        val health = ColabBridgeClient { connection }
            .checkConnection("https://aura.example", "test-token")

        assertEquals("sdxl-inpainting", health.model)
        assertTrue(health.modelLoaded)
        assertEquals("T4", health.gpu)
        assertEquals("Bearer test-token", connection.getRequestProperty("Authorization"))
        assertTrue(connection.disconnected)
    }


    @Test
    fun checkConnection_usesDefaultsForMissingOrWronglyTypedOptionalFields() = runBlocking {
        val json = """{"status":"ok","model":7,"model_loaded":"true","gpu":null}"""
        val connection = FakeHttpURLConnection(
            responseCodeValue = HttpURLConnection.HTTP_OK,
            responseBytes = json.toByteArray(Charsets.UTF_8),
            responseContentType = "application/json",
        )

        val health = ColabBridgeClient { connection }
            .checkConnection("https://aura.example", "test-token")

        assertEquals("SDXL Inpainting", health.model)
        assertEquals(false, health.modelLoaded)
        assertEquals("GPU status unavailable", health.gpu)
    }

    @Test
    fun checkConnection_rejectsMalformedJsonAndNonOkStatus() = runBlocking {
        val invalidPayloads = listOf(
            "{not-json",
            """{"status":"error","message":"ok"}""",
            """{"status":true}""",
        )

        invalidPayloads.forEach { payload ->
            val connection = FakeHttpURLConnection(
                responseCodeValue = HttpURLConnection.HTTP_OK,
                responseBytes = payload.toByteArray(Charsets.UTF_8),
                responseContentType = "application/json",
            )

            try {
                ColabBridgeClient { connection }
                    .checkConnection("https://aura.example", "test-token")
                fail("Expected invalid health payload to be rejected")
            } catch (error: IOException) {
                assertTrue(error.message.orEmpty().isNotBlank())
            }

            assertTrue(connection.disconnected)
        }
    }

    @Test
    fun executeInpaint_rejectsNonImageResponseBytes() = runBlocking {
        val connection = FakeHttpURLConnection(
            responseCodeValue = HttpURLConnection.HTTP_OK,
            responseBytes = byteArrayOf(1, 2, 3, 4),
            responseContentType = "image/png",
        )

        try {
            ColabBridgeClient { connection }.executeInpaint(
                baseUrl = "https://aura.example",
                token = "test-token",
                prompt = "Inpaint",
                imageBytes = PNG_BYTES,
                maskBytes = PNG_BYTES,
            )
            fail("Expected invalid image response to be rejected")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains("not a supported"))
        }

        assertTrue(connection.disconnected)
    }

    private suspend fun assertHttpFailure(
        status: Int,
        expectedMessage: String,
    ) {
        val connection = FakeHttpURLConnection(
            responseCodeValue = status,
            errorBody = "invalid request",
        )

        val client = ColabBridgeClient { connection }

        try {
            client.executeInpaint(
                baseUrl = "https://aura.example",
                token = "test-token",
                prompt = "Inpaint",
                imageBytes = PNG_BYTES,
                maskBytes = PNG_BYTES,
            )

            fail("Expected HTTP $status to fail")

        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains(expectedMessage))
            assertTrue(error.message.orEmpty().contains("invalid request"))
        }

        assertTrue(connection.disconnected)
    }

    private class FakeHttpURLConnection(
        url: URL = URL("https://aura.example/v1/edit"),
        private val responseCodeValue: Int,
        private val responseBytes: ByteArray = byteArrayOf(),
        private val responseContentType: String = "application/octet-stream",
        private val errorBody: String = "",
    ) : HttpURLConnection(url) {

        val requestBody = ByteArrayOutputStream()

        var disconnected = false
            private set

        override fun disconnect() {
            disconnected = true
        }

        override fun usingProxy(): Boolean = false

        override fun connect() = Unit

        override fun getOutputStream() = requestBody

        override fun getResponseCode(): Int = responseCodeValue

        override fun getInputStream() = ByteArrayInputStream(responseBytes)

        override fun getErrorStream() = ByteArrayInputStream(errorBody.toByteArray())

        override fun getContentType(): String = responseContentType
    }

    companion object {
        private val PNG_BYTES = byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A,
            0x01
        )
    }
}
