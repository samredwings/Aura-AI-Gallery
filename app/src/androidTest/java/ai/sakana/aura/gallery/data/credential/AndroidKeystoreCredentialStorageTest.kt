package ai.sakana.aura.gallery.data.credential

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ai.sakana.aura.gallery.data.agent.ColabBridgeCredentialStore
import ai.sakana.aura.gallery.data.agent.ColabBridgeCredentials
import ai.sakana.aura.gallery.data.provider.HuggingFaceCredentialStore
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidKeystoreCredentialStorageTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun clearTestState() {
        listOf(
            STORAGE_PREFS,
            LEGACY_PREFS,
            COLAB_STORAGE_PREFS,
            COLAB_LEGACY_PREFS,
            HF_STORAGE_PREFS,
            HF_LEGACY_PREFS,
        ).forEach(context::deleteSharedPreferences)
        listOf(STORAGE_KEY_ALIAS, COLAB_KEY_ALIAS, HF_KEY_ALIAS, LEGACY_MASTER_KEY_ALIAS).forEach(::deleteKeystoreKey)
    }

    @Test
    fun storesOnlyAuthenticatedCiphertextAndRoundTripsTheCredential() {
        val storage = newStorage()
        storage.migrateFromLegacy(LEGACY_PREFS, setOf(TOKEN_KEY))

        storage.writeStrings(mapOf(TOKEN_KEY to SECRET))

        val raw = context.getSharedPreferences(STORAGE_PREFS, Context.MODE_PRIVATE)
        val encoded = raw.getString(TOKEN_KEY, null)
        assertNotNull(encoded)
        assertTrue(encoded.orEmpty().startsWith("v1."))
        val envelope = encoded.orEmpty().split('.')
        assertEquals(3, envelope.size)
        assertEquals(12, Base64.decode(envelope[1], Base64.NO_WRAP).size)
        assertFalse(raw.all.values.any { it == SECRET })
        val storedKey = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            .getEntry(STORAGE_KEY_ALIAS, null) as KeyStore.SecretKeyEntry
        assertNull("Android Keystore must not export the AES key bytes.", storedKey.secretKey.encoded)
        assertEquals(
            SecureCredentialRead.Value(mapOf(TOKEN_KEY to SECRET)),
            storage.readStrings(setOf(TOKEN_KEY)),
        )
    }

    @Test
    fun modifiedCiphertextFailsAuthenticationInsteadOfReturningCorruptedText() {
        val storage = newStorage()
        storage.migrateFromLegacy(LEGACY_PREFS, setOf(TOKEN_KEY))
        storage.writeStrings(mapOf(TOKEN_KEY to SECRET))
        val preferences = context.getSharedPreferences(STORAGE_PREFS, Context.MODE_PRIVATE)
        val encoded = requireNotNull(preferences.getString(TOKEN_KEY, null))
        val parts = encoded.split('.')
        assertEquals(3, parts.size)
        val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
        ciphertext[ciphertext.lastIndex] = (ciphertext.last().toInt() xor 0x01).toByte()
        val tampered = "${parts[0]}.${parts[1]}.${Base64.encodeToString(ciphertext, Base64.NO_WRAP)}"
        assertTrue(preferences.edit().putString(TOKEN_KEY, tampered).commit())

        assertTrue(storage.readStrings(setOf(TOKEN_KEY)) is SecureCredentialRead.Unreadable)
    }

    @Test
    fun ciphertextCopiedToAnotherCredentialFieldFailsAuthenticatedContextCheck() {
        val storage = newStorage()
        storage.migrateFromLegacy(LEGACY_PREFS, setOf(TOKEN_KEY, OTHER_KEY))
        storage.writeStrings(mapOf(TOKEN_KEY to SECRET))
        val preferences = context.getSharedPreferences(STORAGE_PREFS, Context.MODE_PRIVATE)
        val ciphertext = requireNotNull(preferences.getString(TOKEN_KEY, null))
        assertTrue(preferences.edit().putString(OTHER_KEY, ciphertext).commit())

        assertTrue(storage.readStrings(setOf(OTHER_KEY)) is SecureCredentialRead.Unreadable)
    }

    @Test
    fun legacyEncryptedColabUrlAndTokenAreMigratedBeforeLegacyFileIsDeleted() {
        val legacy = openLegacyPreferences(COLAB_LEGACY_PREFS)
        assertTrue(
            legacy.edit()
                .putString("colab_url", "https://aura.example")
                .putString("colab_token", "colab-secret-token")
                .commit(),
        )

        val store = ColabBridgeCredentialStore(context)

        assertNull(store.initializationError)
        assertEquals("https://aura.example", store.savedUrl())
        assertEquals("colab-secret-token", store.tokenFor("https://aura.example"))
        assertFalse(legacyFile(COLAB_LEGACY_PREFS).exists())
        assertFalse(context.getSharedPreferences(COLAB_STORAGE_PREFS, Context.MODE_PRIVATE).all.values.contains("colab-secret-token"))
    }

    @Test
    fun legacyEncryptedHuggingFaceTokenIsMigratedBeforeLegacyFileIsDeleted() {
        val token = "hf_testtoken123456"
        assertTrue(openLegacyPreferences(HF_LEGACY_PREFS).edit().putString("hf_token", token).commit())

        val store = HuggingFaceCredentialStore(context)

        assertNull(store.initializationError)
        assertEquals(token, store.token())
        assertFalse(legacyFile(HF_LEGACY_PREFS).exists())
        assertFalse(context.getSharedPreferences(HF_STORAGE_PREFS, Context.MODE_PRIVATE).all.values.contains(token))
    }

    @Test
    fun colabCredentialStoreWritesEncryptedValuesAndDisconnectClearsBothFields() {
        val store = ColabBridgeCredentialStore(context)
        assertNull(store.initializationError)

        store.save("https://aura.example", "colab-secret-token")

        assertEquals(
            ColabBridgeCredentials("https://aura.example", "colab-secret-token"),
            store.load(),
        )
        val rawValues = context.getSharedPreferences(COLAB_STORAGE_PREFS, Context.MODE_PRIVATE).all.values
        assertFalse(rawValues.contains("https://aura.example"))
        assertFalse(rawValues.contains("colab-secret-token"))

        store.clear()

        assertNull(store.load())
        assertNull(store.initializationError)
        assertNull(store.readError)
    }

    @Test
    fun huggingFaceCredentialStoreWritesEncryptedTokenAndExplicitRemoveClearsIt() {
        val store = HuggingFaceCredentialStore(context)
        val token = "hf_testtoken123456"
        assertNull(store.initializationError)

        store.save(token)

        assertTrue(store.isConfigured())
        assertEquals(token, store.token())
        assertFalse(
            context.getSharedPreferences(HF_STORAGE_PREFS, Context.MODE_PRIVATE).all.values.contains(token),
        )

        store.clear()

        assertFalse(store.isConfigured())
        assertNull(store.token())
        assertNull(store.initializationError)
    }

    @Test
    fun failedLegacyReadKeepsOriginalFileBlocksWritesAndCanRecoverOnRetry() {
        val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        assertTrue(legacy.edit().putString(TOKEN_KEY, SECRET).commit())
        var failRead = true
        val reader = LegacyEncryptedPreferencesReader { appContext, name ->
            if (failRead) throw IOException("simulated unavailable legacy keystore")
            appContext.getSharedPreferences(name, Context.MODE_PRIVATE)
        }
        val storage = newStorage(reader)

        assertThrows(IOException::class.java) {
            storage.migrateFromLegacy(LEGACY_PREFS, setOf(TOKEN_KEY))
        }
        assertFalse(storage.isReady())
        assertTrue(legacyFile(LEGACY_PREFS).exists())
        assertThrows(IllegalStateException::class.java) {
            storage.writeStrings(mapOf(TOKEN_KEY to "replacement"))
        }

        failRead = false
        storage.migrateFromLegacy(LEGACY_PREFS, setOf(TOKEN_KEY))

        assertTrue(storage.isReady())
        assertEquals(
            SecureCredentialRead.Value(mapOf(TOKEN_KEY to SECRET)),
            storage.readStrings(setOf(TOKEN_KEY)),
        )
        assertFalse(legacyFile(LEGACY_PREFS).exists())
    }

    @Test
    fun lostKeystoreKeyDoesNotGetSilentlyRecreatedOverExistingCiphertext() {
        val storage = newStorage()
        storage.migrateFromLegacy(LEGACY_PREFS, setOf(TOKEN_KEY))
        storage.writeStrings(mapOf(TOKEN_KEY to SECRET))
        deleteKeystoreKey(STORAGE_KEY_ALIAS)
        val reopened = newStorage()

        assertTrue(reopened.readStrings(setOf(TOKEN_KEY)) is SecureCredentialRead.Unreadable)
        assertThrows(GeneralSecurityException::class.java) {
            reopened.writeStrings(mapOf(TOKEN_KEY to "replacement"))
        }
        assertTrue(context.getSharedPreferences(STORAGE_PREFS, Context.MODE_PRIVATE).contains(TOKEN_KEY))
    }

    @Test
    fun explicitClearAfterFailedMigrationDeletesUnreadableLegacyCredential() {
        assertTrue(context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).edit().putString(TOKEN_KEY, SECRET).commit())
        val reader = LegacyEncryptedPreferencesReader { _, _ -> throw IOException("legacy source unavailable") }
        val storage = newStorage(reader)
        assertThrows(IOException::class.java) {
            storage.migrateFromLegacy(LEGACY_PREFS, setOf(TOKEN_KEY))
        }

        storage.clearCredentials(LEGACY_PREFS, setOf(TOKEN_KEY))

        assertTrue(storage.isReady())
        assertEquals(
            SecureCredentialRead.Value(mapOf(TOKEN_KEY to null)),
            storage.readStrings(setOf(TOKEN_KEY)),
        )
        assertFalse(legacyFile(LEGACY_PREFS).exists())
    }

    private fun legacyFile(name: String) = File(File(context.applicationInfo.dataDir, "shared_prefs"), "$name.xml")

    private fun newStorage(
        reader: LegacyEncryptedPreferencesReader = AndroidXEncryptedPreferencesReader(),
    ) = AndroidKeystoreCredentialStorage(context, STORAGE_PREFS, STORAGE_KEY_ALIAS, reader)

    @Suppress("DEPRECATION")
    private fun openLegacyPreferences(name: String): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            name,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun deleteKeystoreKey(alias: String) {
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry(alias)
            }
        }
    }

    private companion object {
        const val SECRET = "credential-that-must-never-be-plaintext"
        const val TOKEN_KEY = "token"
        const val OTHER_KEY = "other"
        const val STORAGE_PREFS = "aura_test_credentials_secure_v1"
        const val LEGACY_PREFS = "aura_test_credentials_legacy"
        const val STORAGE_KEY_ALIAS = "aura_test_credentials_key_v1"
        const val COLAB_STORAGE_PREFS = "aura_colab_bridge_keystore_v1"
        const val COLAB_LEGACY_PREFS = "aura_colab_bridge"
        const val COLAB_KEY_ALIAS = "aura_colab_bridge_key_v1"
        const val HF_STORAGE_PREFS = "aura_huggingface_credentials_keystore_v1"
        const val HF_LEGACY_PREFS = "aura_huggingface_credentials"
        const val HF_KEY_ALIAS = "aura_huggingface_credentials_key_v1"
        const val LEGACY_MASTER_KEY_ALIAS = "_androidx_security_master_key_"
    }
}
