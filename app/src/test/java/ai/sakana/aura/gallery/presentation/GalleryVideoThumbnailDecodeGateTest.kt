package ai.sakana.aura.gallery.presentation

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryVideoThumbnailDecodeGateTest {
    @Test
    fun concurrentNativeVideoDecodesAreLimitedToTwo() = runBlocking {
        val active = AtomicInteger(0)
        val peak = AtomicInteger(0)
        coroutineScope {
            repeat(12) {
                launch {
                    GalleryVideoThumbnailDecodeGate.withPermit {
                        val current = active.incrementAndGet()
                        peak.updateAndGet { previous -> maxOf(previous, current) }
                        delay(15)
                        active.decrementAndGet()
                    }
                }
            }
        }
        assertTrue("more than two thumbnail decodes were active", peak.get() <= 2)
        assertTrue("test did not exercise concurrent decoding", peak.get() > 1)
    }
}
