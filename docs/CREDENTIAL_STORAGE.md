# Aura AI Gallery — credential storage

## Stored credentials

Aura stores only credentials required by the explicitly configured remote providers:

- Google Colab bridge URL and per-session bearer token.
- Hugging Face fine-grained Inference Providers access token.

The two stores use different Android Keystore aliases and different app-private preference files. They are not stored in Room, included in generation metadata, or written to diagnostic logs. The app's backup rules exclude shared preferences, databases and app files; credentials are therefore not part of Aura's local Room backup or Android backup transfer.

## Current encryption format

Each credential value is encrypted with **AES-256-GCM** through `Cipher("AES/GCM/NoPadding")`. Android generates an independent random 96-bit IV for every encryption operation. The stored envelope is versioned (`v1.<base64-iv>.<base64-ciphertext-and-tag>`); the GCM authentication tag is 128 bits. The AES key is generated in the Android Keystore under an app-specific alias and is not exported into the preference file.

Additional authenticated data binds the ciphertext to the application package, preference-store name, field name and envelope version. This detects modified ciphertext and prevents a valid ciphertext value from one field or credential store being copied into another. A missing field remains distinct from unreadable or unauthenticated storage. Cryptographic failures return a generic secure-storage error; provider secrets and exception text are not included in that message.

The encrypted preference file contains ciphertext, IVs and a non-secret migration-complete marker. There is no plaintext credential preference, fallback, or recovery key stored alongside the ciphertext.

## Upgrade migration from older versions

Earlier versions used AndroidX Security Crypto `EncryptedSharedPreferences`. That API is deprecated, so the current runtime uses native Android Keystore AES-GCM for new credential storage. AndroidX Security Crypto is retained only as a compatibility reader for existing encrypted files; it is not used for new writes.

For each credential store, the migration sequence is:

1. Check whether the new store has a committed migration marker.
2. When an old encrypted preferences file exists, open it with the compatibility reader and read only the known credential fields.
3. Encrypt each non-empty value with the new store's Keystore key.
4. Commit all new ciphertext and the migration marker together using a synchronous SharedPreferences transaction.
5. Delete the old encrypted preferences file only after the commit succeeds.

If legacy decryption, key access, encryption or the transaction fails, the original file is preserved and the migration marker remains incomplete. Normal reads and credential writes remain blocked. The user can retry secure storage, or explicitly disconnect/remove the credential to discard the unreadable saved value and enter it again. An existing ciphertext file whose Keystore key has disappeared is never silently re-encrypted with a newly generated key; the user must explicitly clear that credential first.

If the new encrypted values and marker were committed but deletion of the old file failed, a later initialization retries legacy-file deletion. The marker is not treated as permission to fall back to the old credential source.

## Lifecycle and recovery boundaries

- Colab disconnect removes its URL and token from both current and legacy storage.
- Hugging Face remove-token removes the token from both current and legacy storage.
- An explicit clear is destructive by design and may be used to recover from an unreadable legacy credential. It does not happen automatically during initialization.
- Keystore keys are device-bound. Copying the preference file to another installation/device does not transfer the key; the credential must be entered again there.
- App backup excludes shared preferences, so credentials are not included in the app's database backup or Android data extraction. A Room restore does not restore provider credentials.
- Android Keystore availability can depend on device state, user profile and system security configuration. A secure-storage error blocks provider use rather than triggering plaintext storage.

## Verification

`app/src/androidTest/java/ai/sakana/aura/gallery/data/credential/AndroidKeystoreCredentialStorageTest.kt` covers:

- Ciphertext persistence and successful authenticated round-trip.
- GCM tamper detection and authentication binding between credential fields.
- Migration of legacy Colab URL/token and Hugging Face token files.
- Preservation of a legacy file and blocking of writes when the legacy reader fails, followed by successful retry.
- Fail-closed behavior when the new Keystore key is lost while ciphertext remains.
- Explicit clear as the recovery route for unreadable legacy credentials.

The test suite runs against Android Keystore on an emulator; it does not establish hardware-backed key attestation on every physical device. The build still requires the repository's full Android CI verification and real-device acceptance for release sign-off.
