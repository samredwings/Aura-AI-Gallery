package ai.sakana.aura.gallery.diagnostics

/** Removes user media references and credential-like values before logs are persisted or exported. */
internal object DiagnosticRedactor {
    private val contentUri = Regex("(?i)content://[^\\s<>\\\"']+")
    private val fileUri = Regex("(?i)file://[^\\s<>\\\"']+")
    private val externalStoragePath = Regex("(?i)(?:/storage/emulated/\\d+|/sdcard)/[^\\s,;]+")
    private val bearerCredential = Regex("(?i)\\bBearer\\s+[^\\s,;]+")
    private val hfCredential = Regex("\\bhf_[A-Za-z0-9]{20,}\\b")
    private val authorizationAssignment = Regex("(?i)\\bauthorization\\b(\\s*[:=]\\s*)(Bearer\\s+)?[^\\s,;&]+")
    private val secretAssignment = Regex(
        "(?i)\\b(api[_-]?key|access[_-]?token|refresh[_-]?token|token|password|secret)\\b(\\s*[:=]\\s*)(\\\"[^\\\"]*\\\"|'[^']*'|[^\\s,;&]+)",
    )
    private val userContentAssignment = Regex(
        "(?i)\\b(prompt|negative[_-]?prompt|query|ocr[_-]?text|transcript|file[_-]?name|filename|display[_-]?name|media[_-]?name)\\b(\\s*[:=]\\s*)(\\\"[^\\\"]*\\\"|'[^']*'|[^\\s,;&]+)",
    )

    fun redact(value: String): String = value
        .replace(contentUri, "<redacted-media-uri>")
        .replace(fileUri, "<redacted-file-uri>")
        .replace(externalStoragePath, "<redacted-device-path>")
        .replace(bearerCredential, "Bearer <redacted>")
        .replace(hfCredential, "<redacted-token>")
        .replace(authorizationAssignment) { match ->
            "Authorization" + match.groupValues[1] + match.groupValues[2] + "<redacted>"
        }
        .replace(secretAssignment) { match ->
            match.groupValues[1] + match.groupValues[2] + "<redacted>"
        }
        .replace(userContentAssignment) { match ->
            match.groupValues[1] + match.groupValues[2] + "<redacted-user-content>"
        }
}
