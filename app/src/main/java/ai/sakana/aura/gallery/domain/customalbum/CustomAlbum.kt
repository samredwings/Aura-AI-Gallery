package ai.sakana.aura.gallery.domain.customalbum

/** User-created collection of existing MediaStore content URIs. It never owns or copies media. */
data class CustomAlbum(
    val id: String,
    val name: String,
    val mediaUris: List<String>,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
)

object CustomAlbumRules {
    fun normalizeName(name: String): String {
        val normalized = name.trim()
        require(normalized.isNotEmpty()) { "A custom album needs a name." }
        require(normalized.length <= MAX_NAME_LENGTH) {
            "Custom album names must be $MAX_NAME_LENGTH characters or fewer."
        }
        require(normalized.none(Char::isISOControl)) { "Custom album names cannot contain control characters." }
        return normalized
    }

    /** Stores stable content references only; paths, file URIs and malformed references are rejected. */
    fun normalizeMembership(mediaUris: List<String>): List<String> {
        val normalized = mediaUris.map { it.trim() }
        require(normalized.none(String::isEmpty)) { "A custom album cannot contain an empty media reference." }
        normalized.forEach { value ->
            val uri = runCatching { java.net.URI(value) }.getOrElse {
                throw IllegalArgumentException("A custom album contains an invalid media reference.")
            }
            require(uri.scheme?.equals("content", ignoreCase = true) == true && !uri.authority.isNullOrBlank()) {
                "Custom albums can contain only accessible content:// media references."
            }
        }
        return normalized.distinct()
    }

    const val MAX_NAME_LENGTH = 60
}
