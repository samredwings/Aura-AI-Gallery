package ai.sakana.aura.gallery.data.agent

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import okio.Timeout
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class OkHttpCancellationTest {
    @Test
    fun cancellingCoroutineCancelsUnderlyingOkHttpCall() = runBlocking {
        val call = RecordingCall()
        val operation = launch {
            executeCancellable(call) { response: Response -> response.code }
        }
        while (!call.wasEnqueued) yield()
        operation.cancelAndJoin()
        assertTrue("The underlying HTTP call must be cancelled", call.wasCancelled)
    }

    private class RecordingCall : Call {
        private val request = Request.Builder().url("https://example.invalid/").build()
        @Volatile var wasEnqueued = false
            private set
        @Volatile var wasCancelled = false
            private set
        private var callback: Callback? = null

        override fun request(): Request = request
        override fun execute(): Response = error("Synchronous execute is not expected")
        override fun enqueue(responseCallback: Callback) {
            callback = responseCallback
            wasEnqueued = true
        }
        override fun cancel() {
            wasCancelled = true
            callback?.onFailure(this, IOException("cancelled"))
        }
        override fun isExecuted(): Boolean = wasEnqueued
        override fun isCanceled(): Boolean = wasCancelled
        override fun timeout(): Timeout = Timeout.NONE
        override fun clone(): Call = RecordingCall()
    }
}
