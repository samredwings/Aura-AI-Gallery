# Aura Gallery release signing

The Android release build is minified. It is signed only when all four signing values are present in the Gradle process environment. Keep the keystore, passwords, private key and base64-encoded keystore outside the repository. Never commit them to Git, include them in an artifact or share them in logs.

## Stable signing identity for debug and release builds

The current stable Aura signing identity is a self-signed RSA-4096 PKCS#12 keystore with alias `aura-gallery` and certificate SHA-256 fingerprint:

`95:8E:D0:7D:76:91:B4:04:8A:96:FB:A6:F3:EA:44:B9:2F:F2:9C:68:A8:F6:1B:78:05:14:A5:85:48:4E:57:DA`

The private keystore and passwords are distributed separately and must remain outside Git. Both Android verification and the tag-release workflow now run `tools/verify-signing-identity.sh` against this exact SHA-256 fingerprint before using the keystore. A different certificate is rejected before the build/publish step; the verifier never prints passwords or private material.

**This is a new signing identity. It cannot update installations signed by the former build #678 certificate.** Back up any in-app data before removing an older installation to move to this identity.

When all four repository Actions secrets below are configured, the Android verification workflow materializes the keystore in the runner's temporary directory and uses this same identity for both debug APKs and minified release outputs. If the secrets are absent, CI warns and falls back to the runner-generated debug identity; such APKs are not stable across runners and should not be used as update packages. The temporary key file is removed after the verification job.

Configure these GitHub Actions repository secrets before pushing a release tag:

- `AURA_RELEASE_KEYSTORE_BASE64` — base64-encoded JKS or PKCS12 keystore contents.
- `AURA_RELEASE_STORE_PASSWORD` — keystore password.
- `AURA_RELEASE_KEY_ALIAS` — signing key alias.
- `AURA_RELEASE_KEY_PASSWORD` — signing key password.

Optional secret:

- `AURA_RELEASE_STORE_TYPE` — `JKS` or `PKCS12`; defaults to `PKCS12`.

The release workflow fails before building if any required secret is missing or if the keystore certificate fingerprint does not match the documented Aura identity. It does not create or rotate signing keys. Use the existing production signing identity for updates to an existing app; losing that key can prevent compatible updates.

## Main-push verification behavior

The regular Android verification workflow builds debug APKs and a minified release APK. With the four signing secrets configured, the debug APKs and release APK use the same stable certificate. The version-tag workflow additionally verifies and publishes the signed APK and AAB to a GitHub Release.

## Local signing environment

The app build reads these environment values:

- AURA_RELEASE_STORE_FILE — path to the local JKS or PKCS12 keystore.
- AURA_RELEASE_STORE_PASSWORD — keystore password.
- AURA_RELEASE_KEY_ALIAS — signing key alias.
- AURA_RELEASE_KEY_PASSWORD — signing key password.

All four values must be non-empty for the release signing configuration to be enabled. AURA_RELEASE_STORE_TYPE is optional and defaults to PKCS12; set it to JKS for a JKS keystore.

Example shell setup (use your actual secure path and values; do not put passwords directly in shell history):

    export AURA_RELEASE_STORE_FILE=/secure/path/aura-release.p12
    export AURA_RELEASE_STORE_PASSWORD='provided-securely'
    export AURA_RELEASE_KEY_ALIAS=aura-gallery
    export AURA_RELEASE_KEY_PASSWORD='provided-securely'
    export AURA_RELEASE_STORE_TYPE=PKCS12
    ./gradlew --no-daemon :app:assembleRelease

For a JKS keystore, use:

    export AURA_RELEASE_STORE_TYPE=JKS

The local build produces the release APK under app/build/outputs/apk/release/. Verify its signing certificate with Android build tools before distribution.

## Create a new keystore

Create a key only when no existing signing identity is available. Keep the output outside the repository and back it up securely. Losing the key can prevent compatible updates to existing installs.

    keytool -genkeypair -v \
      -keystore /secure/path/aura-release.p12 \
      -storetype PKCS12 \
      -keyalg RSA -keysize 4096 \
      -validity 10000 \
      -alias aura-gallery

Use the matching alias and passwords in the environment. For an existing JKS keystore, use AURA_RELEASE_STORE_TYPE=JKS. The keystore path must remain outside the Git worktree.

## Base64 encoding

Linux:

    base64 -w 0 /secure/path/aura-release.p12

macOS:

    base64 < /secure/path/aura-release.p12 | tr -d '\n'

Do not add the output to source files, workflow logs or artifacts.

## Artifact distinction

- Main-push debug APKs — short-lived Actions artifacts; signed with the stable Aura identity only when the four repository signing secrets are configured.
- Main-push minified release APK — signed with the stable Aura identity when the secrets are configured; otherwise Gradle emits an unsigned validation build.
- Version-tag signed release APK/AAB — signature-verified and published to GitHub Releases by `.github/workflows/release.yml`.

No signing key, private key, password, base64 keystore or production credential is included in this repository. The private `.p12` file is ignored by Git.
