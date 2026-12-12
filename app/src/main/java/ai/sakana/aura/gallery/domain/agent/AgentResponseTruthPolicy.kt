package ai.sakana.aura.gallery.domain.agent

/** Prevents the text model from reporting outcomes that the app has not actually produced. */
internal object AgentResponseTruthPolicy {
    const val EMPTY_RESPONSE_MESSAGE = "I couldn't form a clear response. Please try again."
    const val EDIT_NOT_COMPLETED_MESSAGE =
        "I haven't created or saved an edited image. This action only opens the editor; make your changes there and save a new copy. Your original stays unchanged."

    private val imageEditCompletionClaim = Regex(
        """(?ix)
            \b(?:
                (?:i|we)(?:\s+have|\s*['’]ve)?\s+(?:successfully\s+)?
                    (?:edited|processed|modified|changed|erased|removed|saved|generated|created)
                    \b.{0,120}\b(?:photo|image|picture)\b
                | (?:your|the)\s+(?:edited\s+)?(?:photo|image|picture)\s+
                    (?:has\s+been|was|is)\s+(?:already\s+)?(?:successfully\s+)?
                    (?:edited|processed|modified|changed|erased|removed|saved|generated|created|ready|complete|displayed|shown)
                | (?:already\s+)?(?:processed|edited|modified|saved)\s+(?:your\s+)?(?:photo|image|picture)\b
                | (?:the\s+)?(?:edited\s+)?(?:photo|image|picture)\s+
                    (?:is|has\s+been)\s+(?:already\s+)?(?:displayed|shown|ready|complete|saved|processed|edited|modified)
                | (?:edited|processed|modified|final)\s+(?:photo|image|picture|version|result)\s+
                    (?:is|has\s+been)\s+(?:already\s+)?(?:displayed|shown|ready|complete|saved)
                | here(?:'s|\s+is)\s+(?:your\s+)?(?:edited|processed|modified)\s+(?:photo|image|picture)
                | (?:i|we)(?:\s+have|\s*['’]ve)?\s+(?:finished|completed)\s+(?:editing|processing|modifying)\s+(?:your\s+)?(?:photo|image|picture)
            )\b
        """.trimIndent(),
    )

    fun normalize(message: String): String {
        val candidate = message.trim()
        if (candidate.isEmpty()) return EMPTY_RESPONSE_MESSAGE
        return if (imageEditCompletionClaim.containsMatchIn(candidate)) {
            EDIT_NOT_COMPLETED_MESSAGE
        } else {
            candidate
        }
    }
}
