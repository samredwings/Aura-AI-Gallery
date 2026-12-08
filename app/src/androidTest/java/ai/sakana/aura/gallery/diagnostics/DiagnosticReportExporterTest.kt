package ai.sakana.aura.gallery.diagnostics

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiagnosticReportExporterTest {
    @Test
    fun exportIncludesAllRetainedSegmentsInChronologicalOrder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.filesDir, "diagnostics")
        val originalFiles = directory.listFiles().orEmpty().associate { it.name to it.readBytes() }
        try {
            directory.listFiles().orEmpty().forEach(File::delete)
            directory.mkdirs()
            File(directory, "aura-debug.2.log").writeText("V/Test: oldest retained record\n")
            File(directory, "aura-debug.1.log").writeText("D/Test: previous session record\n")
            File(directory, "aura-debug.log").writeText(
                "I/Test: current session record\nW/Test: warning\nE/Test: error\n",
            )

            val report = DiagnosticReportExporter.create(context).readText()

            assertTrue(report.contains("V/Test: oldest retained record"))
            assertTrue(report.contains("D/Test: previous session record"))
            assertTrue(report.contains("I/Test: current session record"))
            assertTrue(report.contains("W/Test: warning"))
            assertTrue(report.contains("E/Test: error"))
            assertTrue(report.indexOf("oldest retained") < report.indexOf("previous session"))
            assertTrue(report.indexOf("previous session") < report.indexOf("current session"))
            assertTrue(report.contains("app-owned logs only"))
        } finally {
            directory.listFiles().orEmpty().forEach(File::delete)
            originalFiles.forEach { (name, bytes) -> File(directory, name).writeBytes(bytes) }
        }
    }
}
