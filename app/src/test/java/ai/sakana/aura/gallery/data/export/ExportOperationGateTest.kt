package ai.sakana.aura.gallery.data.export

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportOperationGateTest {
    @Test
    fun onlyOneConcurrentMediaExportCanAcquireTheGate() {
        val gate = ExportOperationGate()

        assertTrue(gate.tryAcquire())
        assertFalse(gate.tryAcquire())

        gate.release()

        assertTrue(gate.tryAcquire())
    }
}
