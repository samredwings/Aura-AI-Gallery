package ai.sakana.aura.gallery.data.agent

import java.net.URI

object ColabEndpointRules {
    fun normalizeBaseUrl(value: String): String {
        val trimmed = value.trim().trimEnd('/')
        require(trimmed.isNotBlank()) { "Enter the HTTPS URL printed by your Colab notebook." }
        val uri = runCatching { URI(trimmed) }.getOrElse {
            throw IllegalArgumentException("Enter a valid Colab tunnel URL.")
        }
        require(uri.scheme.equals("https", ignoreCase = true)) { "Colab connections must use HTTPS." }
        require(!uri.host.isNullOrBlank() && uri.userInfo == null && (uri.port == -1 || uri.port == 443)) {
            "Use the HTTPS tunnel address only, without credentials or a custom port."
        }
        require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") {
            "Use the tunnel's base URL without an extra path."
        }
        require(uri.rawQuery == null && uri.rawFragment == null) {
            "The tunnel URL must not contain a query or fragment."
        }
        val host = uri.host.lowercase()
        require(host == "trycloudflare.com" || host.endsWith(".trycloudflare.com")) {
            "Use the HTTPS trycloudflare.com tunnel printed by the Aura Colab notebook."
        }
        return "https://$host"
    }

    fun validateToken(value: String): String {
        val token = value.trim()
        require(token.length >= 32 && token.length <= 256) {
            "Paste the complete access token printed by the Colab notebook."
        }
        require(token.all { it.isLetterOrDigit() || it in "-_" }) {
            "The Colab access token contains unexpected characters."
        }
        return token
    }
}
