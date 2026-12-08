# Aura AI Gallery — Privacy, persistence and Colab hardening

**Date:** 8 December 2026  
**Target branch:** `main`

## Defects addressed

- **Continuation-shot privacy:** introduced a single URI policy that intersects every suggested sequence with the current visible-photo permission snapshot, removes duplicates, rejects stale or inaccessible URIs at save time, and drops groups that no longer contain at least two permitted photos. The Agent now saves only the bounded group it actually showed to the user.
- **Partial Android media grants:** the gallery filters cached image/video rows by the currently granted media collections. With Android selected-media access, cached rows are hidden until a successful live MediaStore reconciliation. A selected-only collection whose scan fails is invalidated and reported as a refresh failure; broad-grant collections can retain rows during transient provider failures. Permission changes made in Android Settings are rechecked on resume.
- **AI Set save acknowledgement:** Agent and continuation-review saves now await the suspend Room use case and report success only after the transaction returns. The review dialog shows a saving state, remains open on failure, and preserves the selection for retry.
- **Permission revocation:** denied access clears continuation suggestions and closes the review dialog alongside the other media-dependent UI state.
- **Colab lifecycle:** connect and periodic health calls retain their OkHttp `Call` and coroutine `Job`, cancel both on background/disconnect, and use a generation token to discard stale responses after resume/reconnect.
- **Inference transport:** separated health, connect, upload, read and total inference timeouts. GPU inference receives a 12-minute total call budget with a 10-minute read timeout; upload writes remain bounded at two minutes. Automatic connection retries are disabled to avoid replaying potentially expensive non-idempotent image-generation POSTs. Redirects remain disabled.

## Regression coverage

- Continuation group filtering, minimum membership, deduplication and stale-URI rejection.
- Partial/full media grants, media-type visibility, selected-only scan failure handling and safe cache invalidation.
- Colab generation freshness and lifecycle-triggered OkHttp call cancellation.
- Network timeout, retry and redirect configuration.

## Verification

The local verification run for this change set completed:

- `:app:testDebugUnitTest` — **309 tests passed**.
- `:app:connectedDebugAndroidTest` — **39 tests passed on each of two Android 15 / API 35 Pixel 9 emulator instances** (78 test executions total).
- Final debug APK installed and launched on Android 15; the process remained alive and no fatal startup exception appeared in the checked log window.
- `:app:lintDebug` — passed, **0 errors and 76 warnings** (existing dependency/KTX/resource/API-level and resource-lifecycle recommendations remain).
- `:app:assembleDebug` — passed.
- `:app:assembleRelease` — passed; minified release APK remains unsigned because release-signing credentials are not configured in this environment.
- `:app:compileDebugAndroidTestKotlin` — passed.
- `git diff --check` — passed.

R8 continues to emit non-fatal Kotlin metadata compatibility warnings. No live Colab GPU session, physical Android handset, thermal/battery profile or full interactive permission-dialog acceptance was available in this verification run. CI on the pushed `main` commit is the final cross-API gate.

## Remaining engineering work

- Add focused Compose interaction tests for the continuation review dialog and partial-permission transition UI.
- Complete physical-device and live Colab inference acceptance.
- Decide and configure protected release-signing secrets before publishing a signed APK.
- Triage the remaining 76 lint warnings and R8 metadata compatibility warnings in a separate dependency/resource cleanup pass.
- Continue the existing roadmap work for automatic character matching, video keyframe intelligence, accessibility/localization, and performance/thermal acceptance.
