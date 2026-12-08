package ai.sakana.aura.gallery.diagnostics

import android.util.Log
import timber.log.Timber
import java.io.File
import java.time.Instant

/** Persists every app-owned Timber priority in private internal storage. */
internal class DiagnosticFileTree(private val logFile: File) : Timber.Tree() {
    @Suppress("LogNotTimber") // Timber must not be called from inside its own Tree failure handler.
    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        val priorityLabel = when (priority) {
            Log.VERBOSE -> "V"
            Log.DEBUG -> "D"
            Log.INFO -> "I"
            Log.WARN -> "W"
            Log.ERROR -> "E"
            Log.ASSERT -> "A"
            else -> priority.toString()
        }
        val safeMessage = DiagnosticRedactor.redact(message).take(MAX_MESSAGE_CHARS)
        val entry = buildString {
            append(Instant.now())
            append(' ')
            append(priorityLabel)
            append('/')
            append(DiagnosticRedactor.redact(tag ?: "Aura").take(MAX_TAG_CHARS))
            append(": ")
            append(safeMessage)
            if (t != null) {
                appendLine()
                append(DiagnosticRedactor.redact(t.stackTraceToString()).take(MAX_STACK_CHARS))
            }
            appendLine()
        }

        try {
            DiagnosticLogStore.append(logFile, entry)
        } catch (_: Exception) {
            // Never persist exception details from a diagnostics write failure.
            Log.w("AuraDiagnostics", "Unable to append diagnostic log")
        }
    }

    private companion object {
        const val MAX_TAG_CHARS = 128
        const val MAX_MESSAGE_CHARS = 8_000
        const val MAX_STACK_CHARS = 16_000
    }
}
