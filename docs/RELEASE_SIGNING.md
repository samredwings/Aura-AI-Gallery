# Aura Gallery release signing

The Android release build is minified. It is signed only when all four signing values are present in the Gradle process environment. Keep the keystore, passwords, private key and base64-encoded keystore outside the repository. Never commit them to Git, include them in an artifact or share them in logs.

## GitHub signed-release workflow

A separate workflow at `.github/workflows/release.yml` runs when a version tag matching `v*` is pushed. It materializes the signing keystore in the runner's temporary directory, passes the signing values to Gradle, verifies the APK signature with `apksigner`, and publishes the APK to a GitHub Release. The temporary keystore is removed after the job.

Configure these GitHub Actions repository secrets before pushing a release tag:

- `AURA_RELEASE_KEYSTORE_BASE64` — base64-encoded JKS or PKCS12 keystore contents.
- `AURA_RELEASE_STORE_PASSWORD` — keystore password.
- `AURA_RELEASE_KEY_ALIAS` — signing key alias.
- `AURA_RELEASE_KEY_PASSWORD` — signing key password.

Optional secret:

- `AURA_RELEASE_STORE_TYPE` — `JKS` or `PKCS12`; defaults to `PKCS12`.

The release workflow fails before building if the required secrets are missing. It does not create or rotate signing keys. Use the existing production signing identity for updates to an existing app; losing that key can prevent compatible updates.

## Main-push verification behavior

The regular Android verification workflow builds a minified release APK to validate R8 and release packaging, but does not sign or publish that APK. It continues to upload debug APK artifacts for testing. Only the version-tag workflow produces the signed GitHub Release artifact.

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

- Main-push debug APK — short-lived Actions artifact, intended for testing.
- Main-push minified release APK — unsigned build output for R8/release packaging verification only.
- Version-tag signed release APK — signature-verified and published to GitHub Releases by `.github/workflows/release.yml`.

No signing key, private key, password or production credential is included in this repository.
