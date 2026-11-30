# Aura Gallery release signing

The Android release build is minified. It is signed only when all four signing values are present in the environment of the Gradle process. Keep the keystore, passwords, private key and base64-encoded keystore outside the repository. Never commit them to Git, include them in an artifact or share them in logs.

## Current repository and CI behavior

The current GitHub Actions workflow builds a minified release APK with :app:assembleRelease, but it does not read repository signing secrets, create a temporary keystore or publish a signed release artifact. The workflow currently publishes the debug APK artifact only.

Adding values as GitHub repository secrets does not, by itself, enable CI signing. The workflow must explicitly map secrets into the Gradle environment, materialize the keystore securely on the runner and clean it up. That integration is not currently implemented.

Without signing variables, the CI release APK is unsigned and is useful for build/minification verification only. Do not distribute it as a production release.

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

## Base64 handling when CI signing is implemented

If a future workflow explicitly supports a base64 keystore secret, Linux can encode a PKCS12 file with:

    base64 -w 0 /secure/path/aura-release.p12

On macOS:

    base64 < /secure/path/aura-release.p12 | tr -d '\n'

Do not add the output to source files, workflow logs or artifacts. A future CI implementation should decode it into a runner-temporary directory with restrictive permissions and remove it in an always-run cleanup step.

## Artifact distinction

- aura-gallery-debug-apk-<run-number> — current GitHub Actions debug APK artifact, intended for testing.
- Minified release APK — built by CI to validate release/minification; unsigned in the current workflow.
- Signed release APK — produced only by a local Gradle build with all four signing environment values, unless a future workflow explicitly implements secure CI signing.

No signing key, private key, password or production credential is included in this repository.
