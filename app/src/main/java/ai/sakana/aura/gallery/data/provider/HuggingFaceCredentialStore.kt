package ai.sakana.aura.gallery.data.provider

import android.content.Context
import ai.sakana.aura.gallery.data.credential.AndroidKeystoreCredentialStorage
import ai.sakana.aura.gallery.data.credential.SecureCredentialRead
import ai.sakana.aura.gallery.domain.provider.HuggingFaceImageRules
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Stores only the user's fine-grained Hugging Face token using a dedicated Android Keystore key. */
@Singleton
class HuggingFaceCredentialStore @Inject constructor(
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

    @Synchronized
    fun retryInitialization() = initializeSecureStorage()

    @Synchronized
    private fun initializeSecureStorage() {
        val result = runCatching {
            secureStorage.migrateFromLegacy(LEGACY_PREFERENCES_NAME, setOf(KEY_TOKEN))
        }
        initializationError = if (result.isSuccess) null else AndroidKeystoreCredentialStorage.INITIALIZATION_ERROR
    }

    fun isConfigured(): Boolean = token() != null

    fun token(): String? = when (val result = secureStorage.readStrings(setOf(KEY_TOKEN))) {
        is SecureCredentialRead.Value -> {
            readError = null
            result.value[KEY_TOKEN]?.takeIf(HuggingFaceImageRules::isValidToken)
        }
        is SecureCredentialRead.Unreadable -> {
            readError = result.message
            null
        }
    }

    fun save(token: String) {
        require(HuggingFaceImageRules.isValidToken(token)) { "Enter a valid Hugging Face access token." }
        check(initializationError == null && secureStorage.isReady()) {
            AndroidKeystoreCredentialStorage.INITIALIZATION_ERROR
        }
        secureStorage.writeStrings(mapOf(KEY_TOKEN to token))
        readError = null
    }

    /** An explicit remove action also clears an unreadable legacy token so the user can recover. */
    fun clear() {
        secureStorage.clearCredentials(LEGACY_PREFERENCES_NAME, setOf(KEY_TOKEN))
        initializationError = null
        readError = null
    }

    private companion object {
        const val LEGACY_PREFERENCES_NAME = "aura_huggingface_credentials"
        const val SECURE_PREFERENCES_NAME = "aura_huggingface_credentials_keystore_v1"
        const val KEY_ALIAS = "aura_huggingface_credentials_key_v1"
        const val KEY_TOKEN = "hf_token"
    }
}
