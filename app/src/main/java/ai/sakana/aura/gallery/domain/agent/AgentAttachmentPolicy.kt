package ai.sakana.aura.gallery.domain.agent

internal object AgentAttachmentPolicy {
    const val MAX_ATTACHMENTS = 9
    fun normalize(uris: Iterable<String>): List<String> = buildList {
        for (raw in uris) {
            val uri = raw.trim()
            if (!uri.startsWith("content://", ignoreCase = true)) continue
            if (uri.length <= "content://".length || contains(uri)) continue
            if (size == MAX_ATTACHMENTS) break
            add(uri)
        }
    }
    fun merge(existing: Iterable<String>, selected: Iterable<String>): List<String> = normalize(existing + selected)
}
