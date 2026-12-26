package ai.sakana.aura.gallery.data.provider

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import com.google.gson.JsonParser
import java.io.IOException

/** Parses the pinned Gradio Space's narrow event-stream response contract. */
internal object ClipSegGradioResponseParser {
    private val baseUrl = "https://taesiri-clipseg.hf.space".toHttpUrl()

    fun parseEventId(body: String): String {
        val eventId = runCatching {
            JsonParser.parseString(body).asJsonObject.get("event_id")?.asString
        }.getOrNull()
        if (eventId.isNullOrBlank() || !eventId.matches(Regex("[A-Za-z0-9_-]{1,128}"))) {
            throw IOException("CLIPSeg returned an invalid queue event.")
        }
        return eventId
    }

    fun parseMaskUrl(eventStream: String): String {
        var currentEvent = ""
        val data = StringBuilder()
        var completed: String? = null
        eventStream.lineSequence().forEach { line ->
            when {
                line.startsWith("event:") -> currentEvent = line.substringAfter(':').trim()
                line.startsWith("data:") -> {
                    if (data.isNotEmpty()) data.append('\n')
                    data.append(line.substringAfter(':').trimStart())
                }
                line.isBlank() -> {
                    when (currentEvent) {
                        "error" -> throw IOException("CLIPSeg couldn't identify that region. Try a shorter target description.")
                        "complete" -> completed = data.toString()
                    }
                    currentEvent = ""
                    data.clear()
                }
            }
        }
        val finalData = completed
            ?: (if (currentEvent == "complete") data.toString() else null)
            ?: throw IOException("CLIPSeg ended before returning a region mask.")
        val outputs = try {
            JsonParser.parseString(finalData).asJsonArray
        } catch (_: Exception) {
            throw IOException("CLIPSeg returned an unreadable region result.")
        }
        if (outputs.size() < 2 || !outputs[1].isJsonObject) throw IOException("CLIPSeg did not return a region mask.")
        val rawUrl = outputs[1].asJsonObject.get("url")?.takeIf { it.isJsonPrimitive }?.asString
            ?.takeIf(String::isNotBlank)
            ?: throw IOException("CLIPSeg did not provide a downloadable mask.")
        return validateMaskUrl(rawUrl).toString()
    }

    internal fun validateMaskUrl(rawUrl: String): HttpUrl {
        val url = baseUrl.resolve(rawUrl)
            ?: throw IOException("CLIPSeg returned an invalid mask location.")
        if (url.scheme != "https" || url.host != baseUrl.host || url.port != baseUrl.port ||
            url.username.isNotEmpty() || url.password.isNotEmpty() ||
            !(url.encodedPath.startsWith("/gradio_api/file=") ||
                url.encodedPath.startsWith("/c/file=") || url.encodedPath.startsWith("/file="))
        ) {
            throw IOException("CLIPSeg returned a mask outside its trusted Space. The file was not downloaded.")
        }
        return url
    }
}
