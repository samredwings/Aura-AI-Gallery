# Aura Gallery UI and Agent Workflow Update — 7 December 2026

## Scope

This update refreshes the primary Photos and Explore experiences, exposes existing visual-intelligence actions as direct workflows, and closes several Colab bridge reliability gaps. It intentionally reuses the existing MediaStore, Room, duplicate-review, editor, AI Erase, AI Set, People and Generation Intelligence implementations instead of introducing parallel persistence or mock controls.

## User-facing changes

### Photos

- Added an editorial `Your moments` header with a visible count and a local-library context line.
- Replaced the filter dropdown with horizontally scrollable, one-tap pills for All media, Photos, Videos and Favorites.
- Kept search, multi-selection, the media grid and existing more-actions behavior.

### Explore workspace

- Added a dedicated Explore workspace with live media, People, AI Set and Recently Deleted counts.
- Added direct routes to the Aura Agent, People, AI Sets, Generation Intelligence, Optimize, Recently Deleted and Settings.
- Added visual workflow shortcuts for continuation-shot review, AI Erase on the latest available photo and tone editing on the latest available photo.
- Editing shortcuts remain disabled when no visible photo is available.
- Added in-context privacy language: media stays local for these workflows, visual similarity is not proof of identity, and imported generator metadata remains unverified until reviewed.

### Continuation-shot review

- Exposed the existing conservative sequence grouper directly from Explore. It uses capture-time proximity, compatible aspect ratios and perceptual-hash similarity; it does not infer identity.
- The gallery filters results to image records and the UI further intersects the candidate URIs with the currently visible/permitted photo set. Video records and media hidden by current permission state are not offered for saving.
- Suggestions appear with thumbnails and capture-time ranges. Nothing is persisted automatically.
- Saving requires selecting a candidate, entering a name and confirming the separate save dialog. The result is a user-confirmed AI Set; source files are not modified or moved.

### Aura Agent

- Refined the Agent model/status header into a contained workspace card.
- Added visible Private Workspace and Actions Require Approval status cues.
- Existing persisted action-review behavior remains in place; the update does not bypass approval.

## Colab bridge and networking

- Canonical HTTPS URLs with an explicit default `:443` port are now normalized and accepted; custom ports, credentials, paths, queries and insecure HTTP remain rejected.
- A connected tunnel is checked immediately when the app resumes and every 60 seconds while foregrounded. The periodic monitor stops in the background and restarts on resume. A failed check marks the bridge disconnected and asks the user to reconnect.
- Cancelling a health check during backgrounding does not falsely mark the tunnel lost or leave the status stuck in a checking state.
- Encrypted credential storage exposes Android Keystore initialization errors and offers a retry action. There is no plaintext fallback, and connection is disabled while secure storage is unavailable.
- The Colab HTTP transport now uses an injected singleton OkHttp client and shared connection pool, bounded connect/read/write/call timeouts, retry-on-connection-failure, and disabled redirects. Disabling redirects prevents an expiring tunnel from forwarding the bearer token or private image upload to another host.
- The health and image endpoints retain response-size limits, image-signature validation, upload-size checks and actionable HTTP error handling.

## Verification performed in the sandbox

Command run:

```bash
./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

Results from this run:

- 298 debug unit tests: 298 passed, 0 failures, 0 errors, 0 skipped.
- `:app:lintDebug`: passed with 76 warnings and no lint errors. Warnings are recorded in `app/build/reports/lint-results-debug.txt`; they include pre-existing API/deprecation and version advisories.
- `:app:assembleDebug`: passed.
- `:app:assembleRelease`: passed with minification. R8 printed non-fatal Kotlin metadata compatibility warnings.
- The release output is unsigned because release-signing environment variables are not configured in this sandbox.
- `git diff --check`: passed.
- Focused Colab transport/network tests were rerun after the follow-up network-pool cleanup and passed.

## Not claimed / remaining acceptance work

- No Android device or emulator was attached (`adb devices` returned no devices), so this update has not been manually exercised through taps, screenshots or real-media interactions in this sandbox.
- The full test/lint/package run preceded a small final cleanup to the Hilt connection-pool provider and AI Set callback; focused tests for the changed network provider/transport then passed. Re-run the complete command on CI after the main-branch push.
- The Colab bridge has been tested with fake HTTP responses, not against a live Google Colab runtime or GPU session.
- Model inference (local Qwen/LaMa) still depends on model compatibility and sufficient device resources; this UI update does not relax model-support checks.
- Existing lint warnings and R8 metadata compatibility warnings were not broadened into an unrelated dependency/toolchain migration.
