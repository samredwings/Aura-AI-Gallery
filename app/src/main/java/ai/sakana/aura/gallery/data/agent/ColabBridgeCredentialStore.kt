package ai.sakana.aura.gallery.data.agent

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import ai.sakana.aura.gallery.data.credential.SecureCredentialRead
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class ColabBridgeCredentials(
    val baseUrl: String,
    val token: String,
)

/** Shared encrypted credential storage for the Aura Agent connection screen and AI Erase. */
@Singleton
class ColabBridgeCredentialStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    @Volatile
    private var preferences: SharedPreferences? = null

    @Volatile
    var initializationError: String? = null
        private set

    @Volatile
    var readError: String? = null
        private set

    init {
        initializePreferences()
    }

    /** Retries Android Keystore and encrypted-preferences setup without falling back to plaintext. */
    @Synchronized
    fun retryInitialization() {
        initializePreferences()
    }

    @Synchronized
    private fun initializePreferences() {
        val result = runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFERENCES_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
        preferences = result.getOrNull()
        initializationError = result.exceptionOrNull()?.let { error ->
            error.message?.takeIf(String::isNotBlank)
                ?: "Android secure storage could not be initialized. Check the device lock screen and retry."
        }
    }

    fun savedUrl(): String? = readCredential {
        preferences?.getString(KEY_COLAB_URL, null)?.takeIf(String::isNotBlank)
    }

    fun tokenFor(baseUrl: String): String? = readCredential {
        val prefs = preferences ?: return@readCredential null
        if (prefs.getString(KEY_COLAB_URL, null) != baseUrl) return@readCredential null
        prefs.getString(KEY_COLAB_TOKEN, null)?.takeIf(String::isNotBlank)
    }

    fun load(): ColabBridgeCredentials? {
        val url = savedUrl() ?: return null
        val token = tokenFor(url) ?: return null
        return ColabBridgeCredentials(url, token)
    }

    fun save(baseUrl: String, token: String) {
        val prefs = requireNotNull(preferences) {
            "Secure credential storage is unavailable on this device."
        }
        prefs.edit()
            .putString(KEY_COLAB_URL, baseUrl)
            .putString(KEY_COLAB_TOKEN, token)
            .apply()
        readError = null
    }

    fun clear() {
        preferences?.edit()?.remove(KEY_COLAB_URL)?.remove(KEY_COLAB_TOKEN)?.apply()
        readError = null
    }

    private fun <T> readCredential(read: () -> T): T? =
        when (val result = SecureCredentialRead.capture(read)) {
            is SecureCredentialRead.Value -> {
                readError = null
                result.value
            }
            is SecureCredentialRead.Unreadable -> {
                readError = result.message
                null
            }
        }

    private companion object {
        const val PREFERENCES_NAME = "aura_colab_bridge"
        const val KEY_COLAB_URL = "colab_url"
        const val KEY_COLAB_TOKEN = "colab_token"
    }
}
