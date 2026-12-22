package ai.sakana.aura.gallery.presentation

import kotlinx.coroutines.CancellationException

/** A published MP4 remains a valid result even when its optional Room history row cannot be saved. */
internal suspend fun recordGeneratedVideoHistory(
    persist: suspend () -> Unit,
    onFailure: (Exception) -> Unit,
): Boolean = try {
    persist()
    true
} catch (_: CancellationException) {
    // Publication is already committed. Do not let a cancelled history write erase the MP4.
    false
} catch (error: Exception) {
    onFailure(error)
    false
}
