package ai.sakana.aura.gallery.diagnostics

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

/** App-private rolling log store. Keeps the current file plus seven older 1 MiB segments. */
internal object DiagnosticLogStore {
    const val CURRENT_LOG_NAME = "aura-debug.log"
    const val MAX_ARCHIVED_FILES = 7
    const val MAX_FILE_BYTES = 1024L * 1024L

    private val lock = Any()

    fun append(currentLog: File, entry: String) {
        val bytes = entry.toByteArray(StandardCharsets.UTF_8)
        synchronized(lock) {
            currentLog.parentFile?.mkdirs()
            if (currentLog.isFile && currentLog.length() + bytes.size > MAX_FILE_BYTES) {
                try {
                    rotate(currentLog)
                } catch (_: IOException) {
                    // Preserve new diagnostics even when rotation cannot complete; storage may temporarily exceed the cap.
                }
            }
            FileOutputStream(currentLog, true).use { output -> output.write(bytes) }
        }
    }

    /** Returns retained segments from oldest to newest, ready for a chronological export. */
    fun logFiles(directory: File): List<File> = buildList {
        for (index in MAX_ARCHIVED_FILES downTo 1) {
            add(File(directory, "aura-debug.$index.log"))
        }
        add(File(directory, CURRENT_LOG_NAME))
    }.filter(File::isFile)

    fun readAll(directory: File): String = logFiles(directory)
        .map { it.readText(StandardCharsets.UTF_8).trimEnd() }
        .filter(String::isNotEmpty)
        .joinToString(separator = "\n")

    private fun rotate(currentLog: File) {
        val directory = currentLog.parentFile ?: throw IOException("Log directory is missing")
        for (index in MAX_ARCHIVED_FILES downTo 1) {
            val source = if (index == 1) currentLog else File(directory, "aura-debug." + (index - 1) + ".log")
            val destination = File(directory, "aura-debug.$index.log")
            if (!source.isFile) continue
            if (destination.exists() && !destination.delete()) {
                throw IOException("Could not replace old diagnostic segment")
            }
            if (!source.renameTo(destination)) {
                try {
                    source.copyTo(destination, overwrite = true)
                    if (!source.delete()) throw IOException("Copied diagnostic segment but could not remove its source")
                } catch (error: Exception) {
                    destination.delete()
                    throw IOException("Could not rotate diagnostic segment", error)
                }
            }
        }
    }
}
