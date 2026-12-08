package ai.sakana.aura.gallery.diagnostics

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticLogStoreTest {
    @Test
    fun `rotates logs and reads retained history oldest first`() {
        val directory = Files.createTempDirectory("aura-diagnostics-rotation").toFile()
        val current = File(directory, DiagnosticLogStore.CURRENT_LOG_NAME)
        val olderEntry = "older-session".padEnd(DiagnosticLogStore.MAX_FILE_BYTES.toInt(), 'o')

        DiagnosticLogStore.append(current, olderEntry)
        DiagnosticLogStore.append(current, "newer-session")

        val history = DiagnosticLogStore.readAll(directory)
        assertTrue(history.indexOf("older-session") < history.indexOf("newer-session"))
        assertEquals(olderEntry, File(directory, "aura-debug.1.log").readText())
        assertEquals("newer-session", current.readText())
    }

    @Test
    fun `keeps current log and configured number of rotated files`() {
        val directory = Files.createTempDirectory("aura-diagnostics-retention").toFile()
        val current = File(directory, DiagnosticLogStore.CURRENT_LOG_NAME)
        val fullEntry = "x".repeat(DiagnosticLogStore.MAX_FILE_BYTES.toInt())

        repeat(DiagnosticLogStore.MAX_ARCHIVED_FILES + 3) { index ->
            DiagnosticLogStore.append(current, "entry-$index".padEnd(fullEntry.length, 'x'))
        }

        assertEquals(DiagnosticLogStore.MAX_ARCHIVED_FILES + 1, DiagnosticLogStore.logFiles(directory).size)
        assertTrue(current.exists())
        assertTrue(File(directory, "aura-debug.${DiagnosticLogStore.MAX_ARCHIVED_FILES}.log").exists())
    }
}
