package ai.sakana.aura.gallery.data.agent

/** Scheduling rules for keeping the optional remote inpainting bridge status honest. */
object ColabHealthPolicy {
    const val CHECK_INTERVAL_MS = 60_000L

    fun shouldCheck(isConnected: Boolean, isChecking: Boolean): Boolean =
        isConnected && !isChecking

    fun shouldApplyResult(requestGeneration: Long, currentGeneration: Long): Boolean =
        requestGeneration == currentGeneration
}
