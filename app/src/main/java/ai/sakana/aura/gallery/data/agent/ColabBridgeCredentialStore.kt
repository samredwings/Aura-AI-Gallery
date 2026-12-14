package ai.sakana.aura.gallery.data.agent

import android.content.Context
import ai.sakana.aura.gallery.data.credential.AndroidKeystoreCredentialStorage
import ai.sakana.aura.gallery.data.credential.SecureCredentialRead
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class ColabBridgeCredentials(
    val baseUrl: String,
    val token: String,
)

/** Shared Android Keystore credential storage for the Aura Agent, video editor and AI Erase. */
@Singleton
class ColabBridgeCredentialStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val secureStorage = AndroidKeystoreCredentialStorage(
        context = context,
        preferencesName = SECURE_PREFERENCES_NAME,
        keyAlias = KEY_ALIAS,
    )

    @Volatile
    var initializationError: String? = null
        private set

    @Volatile
    var readError: String? = null
        private set

    init {
        initializeSecureStorage()
    }

    /** Retries Android Keystore setup and any incomplete legacy migration without plaintext fallback. */
    @Synchronized
    fun retryInitialization() = initializeSecureStorage()

    @Synchronized
    private fun initializeSecureStorage() {
        val result = runCatching {
            secureStorage.migrateFromLegacy(LEGACY_PREFERENCES_NAME, CREDENTIAL_KEYS)
        }
        initializationError = if (result.isSuccess) null else AndroidKeystoreCredentialStorage.INITIALIZATION_ERROR
    }

    fun savedUrl(): String? = readCredentials()?.get(KEY_COLAB_URL)?.takeIf(String::isNotBlank)

    fun tokenFor(baseUrl: String): String? = readCredentials()?.let { values ->
        if (values[KEY_COLAB_URL] != baseUrl) null else values[KEY_COLAB_TOKEN]?.takeIf(String::isNotBlank)
    }

    fun load(): ColabBridgeCredentials? = readCredentials()?.let { values ->
        val url = values[KEY_COLAB_URL]?.takeIf(String::isNotBlank) ?: return@let null
        val token = values[KEY_COLAB_TOKEN]?.takeIf(String::isNotBlank) ?: return@let null
        ColabBridgeCredentials(url, token)
    }

    fun save(baseUrl: String, token: String) {
        check(initializationError == null && secureStorage.isReady()) {
            AndroidKeystoreCredentialStorage.INITIALIZATION_ERROR
        }
        secureStorage.writeStrings(mapOf(KEY_COLAB_URL to baseUrl, KEY_COLAB_TOKEN to token))
        readError = null
    }

    /** An explicit disconnect also permits the user to discard an unreadable legacy credential. */
    fun clear() {
        secureStorage.clearCredentials(LEGACY_PREFERENCES_NAME, CREDENTIAL_KEYS)
        initializationError = null
        readError = null
    }

    private fun readCredentials(): Map<String, String?>? =
        when (val result = secureStorage.readStrings(CREDENTIAL_KEYS)) {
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
        const val LEGACY_PREFERENCES_NAME = "aura_colab_bridge"
        const val SECURE_PREFERENCES_NAME = "aura_colab_bridge_keystore_v1"
        const val KEY_ALIAS = "aura_colab_bridge_key_v1"
        const val KEY_COLAB_URL = "colab_url"
        const val KEY_COLAB_TOKEN = "colab_token"
        val CREDENTIAL_KEYS = setOf(KEY_COLAB_URL, KEY_COLAB_TOKEN)
    }
}
