package ai.sakana.aura.gallery.domain.agent

import java.util.Locale

/**
 * Keeps the selected video reference explicit without sending its private URI or implying
 * that the text-only local chat model has inspected any frames.
 */
object AgentVideoMediaContextPolicy {
    const val CURRENT_VIDEO_QUERY = "__current_video__"

    fun isCurrentVideoReference(query: String): Boolean {
        if (query.trim() == CURRENT_VIDEO_QUERY) return true
        val normalized = query.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        return normalized in setOf(
            "this video", "the video", "current video", "the current video",
            "selected video", "the selected video", "this clip", "the clip",
            "current clip", "the current clip", "selected clip", "the selected clip",
        )
    }

    fun promptWithCurrentVideo(userPrompt: String, durationMillis: Long): String = buildString {
        appendLine("CURRENT VIDEO CONTEXT: A video is selected in Aura. This is selection metadata, not visual analysis.")
        appendLine("Duration: ${durationMillis.coerceAtLeast(0)} milliseconds.")
        appendLine("The local chat model cannot inspect video frames. Do not describe the video's contents or claim you have watched it.")
        appendLine("For an explicit request to edit this selected video, propose open_video_editor(query=\"$CURRENT_VIDEO_QUERY\"). This only opens Video Studio; it does not upload, edit or save anything.")
        append("User request: ").append(userPrompt)
    }
}
