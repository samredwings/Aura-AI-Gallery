package ai.sakana.aura.gallery.data.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

 data class ColabBridgeHealth(
    val model: String,
    val modelLoaded: Boolean,
    val gpu: String,
)

class ColabBridgeClient {
    suspend fun checkConnection(baseUrl: String, token: String): ColabBridgeHealth = withContext(Dispatchers.IO) {
        val connection = (URL("$baseUrl/health").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN) {
                error("Colab rejected the access token. Copy the latest token from the running notebook.")
            }
            if (status !in 200..299) error("Colab returned HTTP $status. Check that the notebook server is still running.")
            val payload = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(payload)
            check(json.optString("status") == "ok") { "The URL did not return an Aura Colab bridge health response." }
            ColabBridgeHealth(
                model = json.optString("model", "SDXL Inpainting"),
                modelLoaded = json.optBoolean("model_loaded", false),
                gpu = json.optString("gpu", "GPU status unavailable"),
            )
        } finally {
            connection.disconnect()
        }
    }
}
