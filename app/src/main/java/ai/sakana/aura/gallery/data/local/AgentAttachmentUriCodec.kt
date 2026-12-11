package ai.sakana.aura.gallery.data.local

import ai.sakana.aura.gallery.domain.agent.AgentAttachmentPolicy
import org.json.JSONArray

internal object AgentAttachmentUriCodec {
    fun encode(uris: Iterable<String>): String = JSONArray(AgentAttachmentPolicy.normalize(uris)).toString()
    fun decode(json: String?): List<String> = runCatching {
        val array = JSONArray(json ?: "[]")
        AgentAttachmentPolicy.normalize((0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) })
    }.getOrDefault(emptyList())
}
