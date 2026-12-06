package ai.sakana.aura.gallery.data.export

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ExportOperationGateTest {
    @Test
    fun onlyOneCallerAcquiresTheGateUnderParallelContention() {
        val gate = ExportOperationGate()
        val workerCount = 8
        val ready = CountDownLatch(workerCount)
        val start = CountDownLatch(1)
        val results = Collections.synchronizedList(mutableListOf<Boolean>())
        val executor = Executors.newFixedThreadPool(workerCount)

        try {
            repeat(workerCount) {
                executor.submit {
                    ready.countDown()
                    start.await()
                    results += gate.tryAcquire()
                }
            }
            assertTrue("All contenders should be ready.", ready.await(2, TimeUnit.SECONDS))
            start.countDown()
            executor.shutdown()
            assertTrue("All contenders should finish.", executor.awaitTermination(2, TimeUnit.SECONDS))

            assertEquals(1, results.count { it })
            gate.release()
            assertTrue(gate.tryAcquire())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun onlyOneConcurrentMediaExportCanAcquireTheGate() {
        val gate = ExportOperationGate()

        assertTrue(gate.tryAcquire())
        assertFalse(gate.tryAcquire())

        gate.release()

        assertTrue(gate.tryAcquire())
    }
}
