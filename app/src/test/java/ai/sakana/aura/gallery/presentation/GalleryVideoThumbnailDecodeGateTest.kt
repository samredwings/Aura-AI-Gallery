package ai.sakana.aura.gallery.presentation

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryVideoThumbnailDecodeGateTest {
    @Test
    fun nativeVideoDecodesAreSerializedToReducePeakCpuAndNativeMemoryPressure() = runBlocking {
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
        assertEquals("more than one native thumbnail decoder was active", 1, peak.get())
    }
}
