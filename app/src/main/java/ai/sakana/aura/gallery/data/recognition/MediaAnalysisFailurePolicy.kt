package ai.sakana.aura.gallery.data.recognition

import java.io.IOException

/** Invalid, unreadable or no-longer-accessible source media must not fail the whole library scan. */
internal object MediaAnalysisFailurePolicy {
    fun shouldSkip(error: Throwable): Boolean = error is IOException || error is SecurityException
}
