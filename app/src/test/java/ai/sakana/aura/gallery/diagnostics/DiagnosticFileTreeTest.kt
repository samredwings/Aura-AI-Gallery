package ai.sakana.aura.gallery.diagnostics

import android.util.Log
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import timber.log.Timber

class DiagnosticFileTreeTest {
    @Test
    fun `persists every Timber priority rather than only errors`() {
        val directory = Files.createTempDirectory("aura-diagnostics-levels").toFile()
        val file = File(directory, DiagnosticLogStore.CURRENT_LOG_NAME)
        Timber.uprootAll()
        Timber.plant(DiagnosticFileTree(file))
        try {
            Timber.tag("TestLog").v("verbose trace")
            Timber.tag("TestLog").d("debug detail")
            Timber.tag("TestLog").i("info event")
            Timber.tag("TestLog").w("warning event")
            Timber.tag("TestLog").e("error event")
            Timber.tag("TestLog").wtf("assert event")
        } finally {
            Timber.uprootAll()
        }

        val report = DiagnosticLogStore.readAll(directory)
        listOf("V/TestLog: verbose trace", "D/TestLog: debug detail", "I/TestLog: info event",
            "W/TestLog: warning event", "E/TestLog: error event", "A/TestLog: assert event")
            .forEach { expected -> assertTrue("Missing $expected", report.contains(expected)) }
    }

    @Test
    fun `redacts private media uris and credentials from messages and stack traces`() {
        val directory = Files.createTempDirectory("aura-diagnostics-redaction").toFile()
        val file = File(directory, DiagnosticLogStore.CURRENT_LOG_NAME)
        Timber.uprootAll()
        Timber.plant(DiagnosticFileTree(file))
        val error = IllegalStateException("failed for content://media/external/images/media/123 with api_key=secret-value")
        try {
            Timber.tag("TestLog").i(error, "Exported content://media/external/images/media/456 using Bearer abcdefghijklmnop")
        } finally {
            Timber.uprootAll()
        }

        val report = DiagnosticLogStore.readAll(directory)
        assertTrue(report.contains("<redacted-media-uri>"))
        assertTrue(report.contains("Bearer <redacted>"))
        assertTrue(report.contains("api_key=<redacted>"))
        assertFalse(report.contains("content://media/external/images/media/123"))
        assertFalse(report.contains("content://media/external/images/media/456"))
        assertFalse(report.contains("secret-value"))
        assertFalse(report.contains("abcdefghijklmnop"))
    }
}
