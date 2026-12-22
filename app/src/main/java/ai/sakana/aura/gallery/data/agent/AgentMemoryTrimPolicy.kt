package ai.sakana.aura.gallery.data.agent

import android.content.ComponentCallbacks2

/** Keeps lifecycle visibility notifications separate from real foreground memory pressure. */
@Suppress("DEPRECATION")
internal object AgentMemoryTrimPolicy {
    fun shouldCancelActiveGeneration(level: Int): Boolean =
        level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
}
