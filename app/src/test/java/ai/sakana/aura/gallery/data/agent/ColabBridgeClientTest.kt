package ai.sakana.aura.gallery.data.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class ColabBridgeClientTest {
    @Test
    fun checkConnection_publicHealthApiIsRetained() {
        val method = ColabBridgeClient::class.java.methods.firstOrNull {
            it.name == "checkConnection" &&
                it.parameterTypes.size == 3 &&
                it.parameterTypes[0] == String::class.java &&
                it.parameterTypes[1] == String::class.java
        }

        assertNotNull(
            "The /health API used by LocalAgentViewModel must remain public.",
            method,
        )
        assertEquals(3, method!!.parameterTypes.size)
        assertNotNull(ColabBridgeHealth::class.java.getDeclaredField("model"))
        assertNotNull(ColabBridgeHealth::class.java.getDeclaredField("modelLoaded"))
        assertNotNull(ColabBridgeHealth::class.java.getDeclaredField("gpu"))
    }

    @Test
    fun executeInpaint_postsMultipartRequestAndReturnsImageBytes() = runBlocking {
        val resultBytes = byteArrayOf(1, 2, 3, 4)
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
        assertEquals(
            "Bearer test-token",
            connection.getRequestProperty("Authorization"),
        )
        assertTrue(
            connection.getRequestProperty("Content-Type")
                .startsWith("multipart/form-data; boundary=")
        )
        assertEquals(
            ColabBridgeClient.CONNECT_TIMEOUT_MS,
            connection.connectTimeout,
        )
        assertEquals(
            ColabBridgeClient.READ_TIMEOUT_MS,
            connection.readTimeout,
        )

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
        assertTrue(result.contentEquals(resultBytes))
        assertTrue(connection.disconnected)
    }

    @Test
    fun executeInpaint_reportsAuthenticationFailure() = runBlocking {
        assertHttpFailure(
            status = HttpURLConnection.HTTP_UNAUTHORIZED,
            expectedMessage = "Colab authentication failed",
        )
        assertHttpFailure(
            status = HttpURLConnection.HTTP_FORBIDDEN,
            expectedMessage = "Colab authentication failed",
        )
    }

    @Test
    fun executeInpaint_reportsValidationFailure() = runBlocking {
        assertHttpFailure(
            status = HttpURLConnection.HTTP_UNPROCESSABLE_ENTITY,
            expectedMessage = "could not validate",
        )
    }

    @Test
    fun executeInpaint_reportsPayloadTooLarge() = runBlocking {
        assertHttpFailure(
            status = HttpURLConnection.HTTP_ENTITY_TOO_LARGE,
            expectedMessage = "HTTP 413",
        )
    }

    @Test
    fun executeInpaint_reportsOtherHttpFailures() = runBlocking {
        assertHttpFailure(
            status = HttpURLConnection.HTTP_INTERNAL_ERROR,
            expectedMessage = "HTTP 500",
        )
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
            throw AssertionError("Expected HTTP $status to fail")
        } catch (error: IOException) {
            assertTrue(
                error.message.orEmpty().contains(expectedMessage)
            )
            assertTrue(
                error.message.orEmpty().contains("invalid request")
            )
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

        override fun getErrorStream() =
            ByteArrayInputStream(errorBody.toByteArray())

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
            0x01,
        )
    }
}
