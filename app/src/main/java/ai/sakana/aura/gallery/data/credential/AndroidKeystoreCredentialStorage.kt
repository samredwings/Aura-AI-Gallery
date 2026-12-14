package ai.sakana.aura.gallery.data.credential

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.WeakHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Opens the deprecated AndroidX format only while migrating an existing installation. */
internal fun interface LegacyEncryptedPreferencesReader {
    fun open(context: Context, preferencesName: String): SharedPreferences
}

/** AndroidX Security Crypto remains a migration-only bridge for credentials saved by older builds. */
internal class AndroidXEncryptedPreferencesReader : LegacyEncryptedPreferencesReader {
    @Suppress("DEPRECATION")
    override fun open(context: Context, preferencesName: String): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            preferencesName,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }
}

/**
 * Small, purpose-built encrypted string store. Credential bytes are protected by a non-exportable
 * AndroidKeyStore AES-256 key and AES/GCM/NoPadding. The preference file contains only ciphertext,
 * random IVs, and a non-secret migration marker. Authentication binds each ciphertext to its store
 * and field name, preventing value swaps between credential fields or stores.
 *
 * Migration is fail-closed: the legacy source is read first, replacement ciphertext and the
 * completion marker are committed together, and only then is the legacy file deleted. No plaintext
 * SharedPreferences fallback exists.
 */
internal class AndroidKeystoreCredentialStorage(
    context: Context,
    private val preferencesName: String,
    private val keyAlias: String,
    private val legacyReader: LegacyEncryptedPreferencesReader = AndroidXEncryptedPreferencesReader(),
) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    private val migrationState = synchronized(MIGRATION_STATES) {
        MIGRATION_STATES.getOrPut(preferences) {
            MigrationState(runCatching { preferences.getBoolean(MIGRATION_COMPLETE_KEY, false) }.getOrDefault(false))
        }
    }

    fun migrateFromLegacy(legacyPreferencesName: String, credentialKeys: Set<String>) = synchronized(migrationState.lock) {
        require(credentialKeys.isNotEmpty())
        require(credentialKeys.none { it == MIGRATION_COMPLETE_KEY })
        if (migrationState.complete) {
            removeLegacyFileIfPresent(legacyPreferencesName)
            return@synchronized
        }

        val legacyFile = legacyPreferencesFile(legacyPreferencesName)
        val legacyValues = if (legacyFile.exists()) {
            val legacy = legacyReader.open(appContext, legacyPreferencesName)
            credentialKeys.associateWith { key -> legacy.getString(key, null) }
        } else {
            credentialKeys.associateWith { null }
        }

        // An unmarked target must never be overwritten: it may contain data from an interrupted or
        // older migration attempt. Preserve it and require recovery instead of guessing ownership.
        val preexistingTargetValues = preferences.all.filterKeys { it != MIGRATION_COMPLETE_KEY }
        check(preexistingTargetValues.isEmpty()) {
            "Secure credential migration found uncommitted target data."
        }

        val nonNullValues = legacyValues.filterValues { it != null }.mapValues { requireNotNull(it.value) }
        val editor = preferences.edit()
        if (nonNullValues.isNotEmpty()) {
            val key = getOrCreateEncryptionKey()
            nonNullValues.forEach { (field, value) -> editor.putString(field, encrypt(key, field, value)) }
        }
        check(editor.putBoolean(MIGRATION_COMPLETE_KEY, true).commit()) {
            "Secure credential migration could not be committed."
        }
        migrationState.complete = true

        removeLegacyFileIfPresent(legacyPreferencesName)
    }

    fun isReady(): Boolean = migrationState.complete

    fun readStrings(keys: Set<String>): SecureCredentialRead<Map<String, String?>> = synchronized(migrationState.lock) {
        if (!migrationState.complete) return@synchronized SecureCredentialRead.Unreadable(INITIALIZATION_ERROR)
        SecureCredentialRead.capture {
            keys.associateWith { field ->
                preferences.getString(field, null)?.let { encoded -> decrypt(getExistingKey(), field, encoded) }
            }
        }
    }

    fun writeStrings(values: Map<String, String>) = synchronized(migrationState.lock) {
        check(isReady()) { INITIALIZATION_ERROR }
        require(values.keys.none { it == MIGRATION_COMPLETE_KEY })

        // Validate every existing ciphertext before allowing a replacement write. In particular,
        // never generate a replacement key over ciphertext whose original key has been lost.
        val existingCiphertexts = preferences.all.filterKeys { it != MIGRATION_COMPLETE_KEY }
        val existingKey = if (existingCiphertexts.isEmpty()) null else getExistingKey()
        existingCiphertexts.forEach { (field, encoded) ->
            require(field is String && encoded is String) { "Secure credential storage is unreadable." }
            decrypt(requireNotNull(existingKey), field, encoded)
        }

        val key = existingKey ?: getOrCreateEncryptionKey()
        val editor = preferences.edit()
        values.forEach { (field, value) -> editor.putString(field, encrypt(key, field, value)) }
        check(editor.commit()) { "Credential could not be saved securely." }
    }

    /** Called only for an explicit user-requested disconnect/remove action. */
    fun clearCredentials(legacyPreferencesName: String, credentialKeys: Set<String>) = synchronized(migrationState.lock) {
        val editor = preferences.edit()
        credentialKeys.forEach(editor::remove)
        check(editor.putBoolean(MIGRATION_COMPLETE_KEY, true).commit()) {
            "Credentials could not be removed from secure storage."
        }
        migrationState.complete = true
        removeLegacyFileIfPresent(legacyPreferencesName)
        deleteKeyIfPresent()
    }

    private fun encrypt(key: SecretKey, field: String, value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(associatedData(field))
        val ciphertext = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        val iv = requireNotNull(cipher.iv)
        check(iv.size == GCM_IV_BYTES) { "Android secure storage generated an invalid IV." }
        return listOf(
            ENVELOPE_VERSION,
            Base64.encodeToString(iv, Base64.NO_WRAP),
            Base64.encodeToString(ciphertext, Base64.NO_WRAP),
        ).joinToString(".")
    }

    private fun decrypt(key: SecretKey, field: String, encoded: String): String {
        val parts = encoded.split('.')
        if (parts.size != 3 || parts[0] != ENVELOPE_VERSION) {
            throw GeneralSecurityException("Unsupported secure credential envelope.")
        }
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
        if (iv.size != GCM_IV_BYTES || ciphertext.size < GCM_TAG_BYTES) {
            throw GeneralSecurityException("Invalid secure credential envelope.")
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(associatedData(field))
        return String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
    }

    private fun associatedData(field: String): ByteArray =
        "${appContext.packageName}:$preferencesName:$field:$ENVELOPE_VERSION".toByteArray(StandardCharsets.UTF_8)

    private fun getExistingKey(): SecretKey {
        val keyStore = androidKeyStore()
        val entry = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
            ?: throw GeneralSecurityException("The Android secure-storage key is unavailable.")
        return entry.secretKey
    }

    private fun getOrCreateEncryptionKey(): SecretKey {
        val keyStore = androidKeyStore()
        val existing = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val hasCiphertext = preferences.all.any { (field, value) ->
            field != MIGRATION_COMPLETE_KEY && value is String && value.startsWith("$ENVELOPE_VERSION.")
        }
        check(!hasCiphertext) { "The Android secure-storage key is unavailable; existing credentials were preserved." }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setKeySize(KEY_SIZE_BITS)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun androidKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun deleteKeyIfPresent() {
        runCatching { androidKeyStore().deleteEntry(keyAlias) }
    }

    private fun legacyPreferencesFile(name: String): File =
        File(File(appContext.applicationInfo.dataDir, "shared_prefs"), "$name.xml")

    private fun removeLegacyFileIfPresent(name: String) {
        val file = legacyPreferencesFile(name)
        if (!file.exists()) return
        appContext.deleteSharedPreferences(name)
        check(!file.exists()) { "The previous encrypted credential file could not be removed." }
    }

    private class MigrationState(@Volatile var complete: Boolean) {
        val lock = Any()
    }

    companion object {
        private val MIGRATION_STATES = WeakHashMap<SharedPreferences, MigrationState>()

        const val INITIALIZATION_ERROR =
            "Aura could not safely migrate saved credentials to Android secure storage. Retry secure storage or clear and re-enter the credential."

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_SIZE_BITS = 256
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
        private const val GCM_IV_BYTES = 12
        private const val ENVELOPE_VERSION = "v1"
        private const val MIGRATION_COMPLETE_KEY = "_migration_complete_v1"
    }
}
