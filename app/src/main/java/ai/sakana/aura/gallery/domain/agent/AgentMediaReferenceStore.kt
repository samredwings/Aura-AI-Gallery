package ai.sakana.aura.gallery.domain.agent

import ai.sakana.aura.gallery.domain.model.MediaItem
import java.util.UUID

/**
 * Opaque, process-local references for model-facing media results.
 *
 * The model receives only mref_<random> tokens. A handler resolves a token against the current
 * permission-filtered media snapshot; raw content URIs never cross the model tool-result boundary.
 * Tokens intentionally expire after process death, after 15 minutes, or when evicted from the
 * bounded cache. A stale reference fails closed and the user can run search again.
 */
object AgentMediaReferenceStore {
    private data class Entry(val contentUri: String, val expiresAtEpochMillis: Long)

    private const val PREFIX = "mref_"
    private const val TTL_MILLIS = 15 * 60 * 1_000L
    private const val MAX_REFERENCES = 256
    private val TOKEN_PATTERN = Regex("mref_[a-f0-9]{32}")
    private val entries = LinkedHashMap<String, Entry>()

    @Synchronized
    fun issue(contentUri: String, nowEpochMillis: Long = System.currentTimeMillis()): String {
        require(contentUri.startsWith("content://") && contentUri.length <= 512) {
            "Only bounded app-accessible content URIs can be referenced."
        }
        purgeExpired(nowEpochMillis)
        while (entries.size >= MAX_REFERENCES) {
            val oldest = entries.entries.firstOrNull()?.key ?: break
            entries.remove(oldest)
        }
        val token = PREFIX + UUID.randomUUID().toString().replace("-", "")
        entries[token] = Entry(contentUri, Math.addExact(nowEpochMillis, TTL_MILLIS))
        return token
    }

    @Synchronized
    fun resolve(
        mediaRef: String,
        currentlyAccessibleItems: Collection<MediaItem>,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): MediaItem? {
        if (!TOKEN_PATTERN.matches(mediaRef)) return null
        purgeExpired(nowEpochMillis)
        val uri = entries[mediaRef]?.contentUri ?: return null
        return currentlyAccessibleItems.firstOrNull { it.contentUri == uri }
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    private fun purgeExpired(nowEpochMillis: Long) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.expiresAtEpochMillis <= nowEpochMillis) iterator.remove()
        }
    }
}
