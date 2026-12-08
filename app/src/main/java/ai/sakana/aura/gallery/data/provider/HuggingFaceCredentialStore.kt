package ai.sakana.aura.gallery.data.provider

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import ai.sakana.aura.gallery.data.credential.SecureCredentialRead
import ai.sakana.aura.gallery.domain.provider.HuggingFaceImageRules
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Stores only the user's fine-grained Hugging Face token in Android Keystore-backed prefs. */
@Singleton
class HuggingFaceCredentialStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    @Volatile private var preferences: SharedPreferences? = null

    @Volatile var initializationError: String? = null
        private set

    @Volatile var readError: String? = null
        private set

    init { initialize() }

    @Synchronized
    fun retryInitialization() { initialize() }

    @Synchronized
    private fun initialize() {
        val result = runCatching {
            val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                context,
                PREFERENCES_NAME,
                key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
        preferences = result.getOrNull()
        initializationError = result.exceptionOrNull()?.message?.takeIf(String::isNotBlank)
            ?: result.exceptionOrNull()?.let { "Android secure storage could not be initialized. Check the device lock screen and retry." }
    }

    fun isConfigured(): Boolean = readCredential {
        !preferences?.getString(KEY_TOKEN, null).isNullOrBlank()
    } ?: false

    fun token(): String? = readCredential {
        preferences?.getString(KEY_TOKEN, null)?.takeIf(HuggingFaceImageRules::isValidToken)
    }

    fun save(token: String) {
        require(HuggingFaceImageRules.isValidToken(token)) { "Enter a valid Hugging Face access token." }
        val prefs = requireNotNull(preferences) { "Secure credential storage is unavailable. ${initializationError.orEmpty()}" }
        check(prefs.edit().putString(KEY_TOKEN, token).commit()) { "Hugging Face token could not be saved securely." }
        readError = null
    }

    fun clear() {
        val prefs = preferences ?: return
        check(prefs.edit().remove(KEY_TOKEN).commit()) { "Hugging Face token could not be removed from secure storage." }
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
        const val PREFERENCES_NAME = "aura_huggingface_credentials"
        const val KEY_TOKEN = "hf_token"
    }
}
