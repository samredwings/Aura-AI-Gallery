package ai.sakana.aura.gallery.data.provider

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.ArrayDeque

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HuggingFaceClipSegClientTest {
    @Test
    fun createMaskUploadsOnlyTheSelectedPreviewAndDownloadsTheMaskFromThePinnedSpace() = runBlocking {
        val recorder = RecordingInterceptor(
            ResponseSpec(200, """{"event_id":"event_123"}""".toByteArray(), "application/json"),
            ResponseSpec(200, "event: complete\ndata: [{},{\"url\":\"https://taesiri-clipseg.hf.space/c/file=/tmp/mask.png\"},{}]\n\n".toByteArray(), "text/event-stream"),
            ResponseSpec(200, PNG_BYTES, "image/png"),
        )

        val result = newClient(recorder).createMask(PNG_BYTES, "the dress", 1, 1)

        assertArrayEquals(PNG_BYTES, result)
        assertEquals(3, recorder.requests.size)
        assertEquals("https://taesiri-clipseg.hf.space/gradio_api/call/process_image", recorder.requests[0].url.toString())
        assertEquals("POST", recorder.requests[0].method)
        assertEquals("https://taesiri-clipseg.hf.space/gradio_api/call/process_image/event_123", recorder.requests[1].url.toString())
        assertEquals("GET", recorder.requests[1].method)
        assertEquals("https://taesiri-clipseg.hf.space/c/file=/tmp/mask.png", recorder.requests[2].url.toString())
        assertTrue(recorder.requests.all { it.header("Authorization") == null })
        assertTrue(recorder.requests.all { it.header("X-HF-Authorization") == "Bearer hf_testtoken123456" })

        val payload = JSONObject(Buffer().also { recorder.requests[0].body!!.writeTo(it) }.readUtf8())
        val args = payload.getJSONArray("data")
        val image = args.getJSONObject(0)
        assertTrue(image.getString("url").startsWith("data:image/jpeg;base64,"))
        assertEquals("the dress", args.getString(1))
        assertEquals(0.4, args.getDouble(2), 0.001)
        assertEquals(0.5, args.getDouble(3), 0.001)
        assertFalse(args.getBoolean(4))
    }

    @Test
    fun createMaskRejectsAnUntrustedMaskUrlBeforeDownloadingIt() = runBlocking {
        val recorder = RecordingInterceptor(
            ResponseSpec(200, """{"event_id":"event_123"}""".toByteArray(), "application/json"),
            ResponseSpec(200, "event: complete\ndata: [{},{\"url\":\"https://attacker.example/mask.png\"},{}]\n\n".toByteArray(), "text/event-stream"),
        )

        val error = runCatching { newClient(recorder).createMask(PNG_BYTES, "the dress", 1, 1) }.exceptionOrNull()

        assertTrue(error is IOException)
        assertEquals("The client must not download a mask from another host", 2, recorder.requests.size)
        assertTrue(recorder.requests.all { it.header("X-HF-Authorization") == "Bearer hf_testtoken123456" })
    }

    private fun newClient(interceptor: Interceptor) = HuggingFaceClipSegClient(
        OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .followRedirects(false)
            .followSslRedirects(false)
            .build(),
        { "hf_testtoken123456" },
    )

    private class RecordingInterceptor(vararg specs: ResponseSpec) : Interceptor {
        private val queue = ArrayDeque(specs.toList())
        val requests = mutableListOf<Request>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            requests += request
            val spec = queue.removeFirst()
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(spec.code)
                .message("test")
                .body(spec.body.toResponseBody(spec.mimeType.toMediaTypeOrNull()))
                .build()
        }
    }

    private data class ResponseSpec(val code: Int, val body: ByteArray, val mimeType: String)

    private companion object {
        val PNG_BYTES = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAAAAAA6fptVAAAACklEQVR4nGP4DwABAQEAsTj2FAAAAABJRU5ErkJggg==",
        )
    }
}
