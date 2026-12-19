# Aura AI Gallery — Build Completion and Release Acceptance Guide

**Revalidated:** 13 December 2026
**Repository:** `samredwings/Aura-AI-Gallery`  
**Branch policy:** one review branch per task; merge completed work to `main`  
**Reviewed application-source checkpoint:** `2eddfcdc11f740cb083319edd2bf97cd4af8f2ec`
**Matching Android CI:** [Run #492](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/49019464260) — **pending at last check**

This is the current execution document for taking the committed Android application from a green CI build to a product-complete, release-accepted build. It supersedes earlier build-status statements that refer to the 3–8 December source snapshots. It does not claim that unimplemented product requirements or physical-device gates have passed.

## 15 December addendum — newer repository checkpoint

The guide's 13 December checkpoint and run #492 below are historical. GitHub `main` subsequently advanced to merge commit `496a0ffaea4ca0e00689bd0dacdbfe34675a2b8f` through PR #22. Main-push workflow run [#568](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/49516662126) for that merge commit was cancelled. PR #22 run [#565](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/49512092927) passed on the PR head `e02a9fe`, not on the merge commit. Do not describe the latest main checkpoint as remotely green until a completed run matches its SHA.

Room is now version 18, with schema 18 authoritative and v15/v16/v17 retained as migration inputs. The v17→v18 migration separates Android MediaStore trash from Aura-only recovery state. The v16→v17 instrumentation test verifies that the unused edit-job table is removed while media and Agent memories survive. The current pull request extracts the existing system prompt into a shared builder and enables the existing universal and ARM64 debug APK artifacts on pull-request runs; its exact CI result is still pending.


## 1. Current build verdict

### Local validation status: passed; matching GitHub Actions status pending

The audited application-source checkpoint is `2eddfcdc11f740cb083319edd2bf97cd4af8f2ec` (13 December 2026). Its matching GitHub Android workflow run #492 was pending when last checked. The 11 December run #406 is historical green evidence only; it must not be presented as the current source result.

Local gates passed on the audited source checkpoint: 501 debug unit tests, 501 release unit tests, 57/57 connected Android instrumentation tests on API 35, `:app:check`, `:app:lintDebug`, debug/release APK assembly and release AAB assembly. GitHub Actions remains pending for run #492.

### Historical CI evidence — run #406 (11 December)

The following table records what that older successful run covered; it is not the verification result for source checkpoint `2eddfdc`.

All three jobs passed on that historical source:

| CI job | Result | Verified scope |
|---|---|---|
| `verify` | Passed | Gradle wrapper and benchmark fixtures; Kotlin source integrity; compile, unit tests and lint; universal debug APK; minified release APK; generated app version; Room v14 and v7 schema snapshots; migration instrumentation; universal APK artifact; ARM64 debug APK archive, signature, alignment and ABI validation |
| Android API 34 instrumentation | Passed | Configured connected instrumentation suite on API 34 emulator |
| Android API 36 instrumentation | Passed | Configured connected instrumentation suite on API 36 emulator |

The verify job also ran Room migration instrumentation on API 35. The workflow uploaded universal and ARM64-only debug APK artifacts. Main-push artifacts are retained for 14 days.

**There is no currently evidenced CI compile blocker at the reviewed HEAD.** Run #405 failed on the previous source revision because of a Kotlin delimiter issue; run #406 on the subsequent fix commit passed. Do not use #405 as the current build verdict.

### Product/release status: not complete yet

A green CI run means the exact source revision compiled, passed its configured checks and emulator suites, and produced verified debug/release build outputs. It does not mean all requested user-facing workflows, real-device performance, live provider behavior, recognition quality, accessibility, or signed store distribution are complete.

The distinction is important:

- **Build pipeline complete for this commit:** yes.
- **All requested product UX implemented:** no.
- **Physical-device and model-quality acceptance:** still open.
- **Signed production release published:** not yet evidenced.

## 2. What the latest commit changed

At the 11 December source checkpoint, commit `a835d16876286d91709f24572d802f2d96a52533` modified 11 source/test files.

| Area | Change in the latest commit |
|---|---|
| Editor crop preview | Added source dimensions after explicit rotation; quarter-turn rotations swap width/height for preview geometry. |
| Crop regression coverage | Added tests for 90°, 180° and -90° rotation cases. |
| Saved edit handoff | If MediaStore has not indexed a newly written derivative yet, the gallery verifies that the returned content URI is readable and opens it directly; it no longer reports a false missing-result state. Original media remains unchanged. |
| Recognition progress | Worker stage labels now flow into the ViewModel and People/AI Sets UI, distinguishing queued/model preparation/analysis states instead of showing a generic placeholder. |
| Permission/lifecycle refresh | Initial lifecycle catch-up resume is ignored so it does not trigger a redundant refresh; permission-scoped refresh logic is kept explicit. |
| Agent model status | Qwen chat and LaMa image-edit status are rendered in compact side-by-side cards. |
| People | Added visible detected-face media cards and face-sample counts. |

Relevant current files:
- [Editor crop preview rules](../app/src/main/java/ai/sakana/aura/gallery/domain/editing/EditorCropPreviewRules.kt)
- [Crop preview regression tests](../app/src/test/java/ai/sakana/aura/gallery/domain/editing/EditorCropPreviewRulesTest.kt)
- [Gallery route, saved derivative handling and navigation](../app/src/main/java/ai/sakana/aura/gallery/presentation/GalleryScreen.kt)
- [Recognition progress policy](../app/src/main/java/ai/sakana/aura/gallery/presentation/RecognitionWorkProgressPolicy.kt)
- [Recognition worker](../app/src/main/java/ai/sakana/aura/gallery/worker/RecognitionWorker.kt)
- [Agent workspace](../app/src/main/java/ai/sakana/aura/gallery/presentation/LocalAgentScreen.kt)
- [People screen](../app/src/main/java/ai/sakana/aura/gallery/presentation/PeopleScreen.kt)

## 3. Reconciliation of the earlier audit findings

The uploaded 3 December full-build audit and 8 December live-repository audit are historical snapshots. The following findings were checked against later source/docs and must not be reopened as if they were still confirmed defects.

| Earlier finding | Current source evidence | Current disposition |
|---|---|---|
| Diagnostic records persisted raw message/throwable text | `DiagnosticFileTree` runs message, tag and stack trace through `DiagnosticRedactor` before append. | Fixed in source; retain regression coverage and review exported reports before sharing. |
| Colab health response was unbounded / redirects could forward private data | `ColabBridgeClient` uses the injected OkHttp client, bounded health/error/result body reads and a no-redirect network policy. | Fixed in source; live bridge/account test remains open. |
| Cached model was only size-checked | `AgentModelManager.modelFile()` verifies against the model catalog SHA-256 through `AgentModelDownloadIntegrity`. | Fixed in source; still validate download/recovery on real supported devices. |
| Stream parser assumed message property order / truncation was silent | `AgentMessageStreamDecoder` walks top-level JSON fields, bounds its buffers and exposes `isTruncated`. | Fixed in source; preserve parser/UI regression tests. |
| Agent pending proposals were memory-only / could be auto-replayed | Room-backed pending action rows are restored for review; explicit approval atomically consumes the batch before execution. | Fixed in source; process-death and repeated-tap device acceptance remains desirable. |
| Colab health did not recheck on resume | `LocalAgentViewModel` includes lifecycle callbacks and a foreground health monitor with generation checks. | Fixed in source; validate with a live user-owned Colab runtime. |
| Agent message history was unbounded | DAO retention is capped to the newest 500 messages; the UI restores the latest 100. | Fixed in source. |
| PNG alpha was lost for all edits | Export format policy uses PNG for alpha-bearing output and JPEG for opaque output. | Fixed in source; varied-image/device round-trip acceptance remains open. |
| Missing DI/network modules, :443 parsing and secure-preference error ambiguity | Network/DB modules exist; Colab endpoint handling accepts explicit default HTTPS port; encrypted preference initialization/read failures are surfaced without plaintext fallback. | Earlier findings are stale; keep their tests. |
| Generation Intelligence schema was disconnected/dead | Room v14, repository, ViewModel, screen, navigation and DAO instrumentation are present. | Earlier finding is obsolete; automatic character intelligence remains a separate feature gap. |

The 8 December reconciliation document remains useful as historical provenance, but the latest source SHA and run #406 are the build baseline for this guide.

## 4. Remaining product gaps against the final Android UX direction

The target is a native, photo-first Android application: no desktop dashboard layout, no permanent bottom navigation, and one floating Aura Agent entry point. Editing should be orchestrated in the Agent conversation, with the processing engines reused behind the conversational workflow.

| Priority | Required completion | Current revalidation |
|---|---|---|
| P0 — navigation | Remove the persistent Photos/Albums/Explore bottom bar. | Done: active primary screens use the overflow navigation sheet; `AuraBottomBar` is only an unused definition, with no active call site. |
| P0 — Agent entry | Replace the expandable edit/info/chat FAB menu with one direct floating Aura Agent action. | Done: one direct draggable orb opens Agent and passes current selected-media context. |
| P0 — unified edit flow | Make the Agent the primary owner of erase, object/text removal, adjustments, replacement/background operations and supported generative edits. | Agent actions still route into standalone `AiEraseScreen` and `AuraEditorScreen`; keep LaMa/Colab/export/version logic, but orchestrate it from a shared Agent workspace. |
| P0 — conversation media | Support photo attachments in the conversation and rich result cards for generated/edited outputs. | Selected media appears as an “OPEN PHOTO” context row outside the thread; `AgentThread` currently renders text/timestamp bubbles. `AgentComposer` has text entry and skill import, not a gallery attachment picker. |
| P0 — result review | After an edit, show before/after comparison, retry/re-prompt, save as a new version and share. | Non-destructive saving and version history exist, but a generic inline before/after result-review stage is not evidenced. |
| P1 — viewer | Add pinch zoom, pan and double-tap zoom while retaining swipe previous/next. | Horizontal swipe navigation exists; the viewer source does not show zoom/pan gesture handling. |
| P1 — albums | Add user-managed album create, rename, delete and add/remove membership. | Albums screen currently presents MediaStore-derived virtual/folder groupings with a fixed three-column grid; custom album CRUD/membership is not evidenced. |
| P1 — provider/settings | Provide one provider manager for LocalDream (offline), Colab and Hugging Face, plus Auto / On-device only / Online only processing policy and explicit per-operation cloud approval. | Colab settings are present; Hugging Face is configured through Image Studio separately; LocalDream and a unified provider/processing policy are not present in Settings. |
| P1 — settings completeness | Add appropriate appearance, cache-management and permission-status controls. | Storage and diagnostics are present; dedicated cache-clear/appearance settings were not evidenced in the inspected screen. |
| P1 — responsive/accessibility | Verify compact phones, large phones, tablets, landscape, TalkBack, keyboard navigation, touch targets and contrast. | Responsive tablet/landscape and full accessibility acceptance have not been demonstrated by the current source/CI audit. |


### 13 December data-safety and media revalidation

- **Optimize/storage (H1): implemented for duplicate candidates.** The duplicate-review UI lets the user keep one selected copy and permanently delete the other MediaStore-backed copies. Aura requires an in-app confirmation, then Android system approval (including API-specific recoverable/bulk request handling). The manager rejects Photo Picker and app-private file URIs; do not describe this as a universal file cleaner.
- **Backup (H2): local database protection implemented; cloud backup remains deferred.** Settings offers password-encrypted Room database export/restore for Aura metadata and state. Original photos/videos remain in MediaStore and are not embedded in the backup; restore requires a compatible schema. No cloud provider sync is claimed.
- **Startup crash:** `AuraLaunchOverlay` now uses a supported vector drawable; `MainActivityStartupTest` covers first Compose-frame launch.
- **Video keyframe indexing:** uses resumable 100-item round-robin batches and surfaces current stage/first error. A real local MP4 test exercises frame extraction and the packaged embedding model.
- **Picker/viewer:** non-persistable selected URIs are copied to private storage; sharing/open-in-app uses FileProvider URIs. Coil decode and share-URI access are covered on API 35.
- **Agent safety wording:** the Agent still cannot perform deletion itself, but points users to Optimize for the separately confirmed MediaStore duplicate flow.
- **Video editor limitations:** Remove/Replace text, Lighting, Restore, Enhance and 2× Upscale controls exist. Text masks are propagated by optical flow and inpainted frame-by-frame; this is not temporal video diffusion, so tracking drift/flicker remain possible. Lighting uses OpenCV correction, not a learned relighting model. Real Colab GPU sample-video quality remains open.

The 13 December emulator performance result **fails** the M1 target. See [the measurement report](performance/scrolling-1000-items-2026-12-13.md); physical-device acceptance is still required. Two non-fatal R8 async-provider warnings remain during release shrinking.


Source pointers:
- [Gallery navigation and routes](../app/src/main/java/ai/sakana/aura/gallery/presentation/GalleryScreen.kt#L740)
- [Bottom navigation component](../app/src/main/java/ai/sakana/aura/gallery/presentation/GalleryNavigationComponents.kt)
- [Expandable Agent FAB](../app/src/main/java/ai/sakana/aura/gallery/presentation/FloatingAgentActions.kt)
- [Media viewer gestures](../app/src/main/java/ai/sakana/aura/gallery/presentation/MediaViewerScreen.kt#L130)
- [Agent message thread](../app/src/main/java/ai/sakana/aura/gallery/presentation/AgentThread.kt#L100)
- [Agent composer](../app/src/main/java/ai/sakana/aura/gallery/presentation/AgentComposer.kt)
- [Albums](../app/src/main/java/ai/sakana/aura/gallery/presentation/AlbumsScreen.kt)
- [Settings](../app/src/main/java/ai/sakana/aura/gallery/presentation/SettingsScreen.kt)

Implementation rule: converge the UI without deleting working processing services, Room histories, version restore, masks, local/Colab selection or credential protections. The original photo must remain immutable and every successful edit must be a separate version/derivative.

## 5. Generation Intelligence completion

### Present in the current implementation

- Room v14 provenance, media relationship, fictional-character, member, visual-feature and character-reference persistence.
- Bounded allowlisted ComfyUI/AUTOMATIC1111 PNG metadata import; metadata is unverified until user confirmation and raw prompt text is not retained.
- User-managed fictional-character groups separate from personal People groups.
- Manual, user-confirmed lineage and relationship links.
- Primary/supporting reference-image links.
- Smart Collections views.
- User-triggered video indexing: up to 100 videos per run and up to six representative 224px frames per video. These are scene-context features stored against the parent video, not extra gallery files and not identity evidence.

### Still required for the advanced architecture

1. First-party Aura generation-job capture and provenance (`AURA_JOB`, job/parent/version identifiers).
2. A dedicated, versioned fictional-character/subject descriptor model and inference adapter.
3. Automatic candidate matching across changed face, hairstyle, outfit, pose, view angle, art style and scene, with user review and reversible corrections. Do not reuse SFace personal identity embeddings or general scene vectors as proof of fictional-character identity.
4. Automatic video scene-change/keyframe relations and cross-video character continuity.
5. Labelled datasets and measured precision/recall, false-merge and false-split rates, plus model/license, storage-security, privacy, thermal, memory and battery evaluation.
6. More complete search, timeline/sequence review, bulk reversible corrections and exclusion/privacy settings for Smart Collections.

Treat these as an explicit staged feature milestone, not as an Android build failure. See [Generation Intelligence](GENERATION_INTELLIGENCE.md).

## 6. Ordered implementation plan

### Wave 1 — finish the agreed phone-first navigation and Agent flow

- Remove the global bottom bar and replace the expandable FAB with one direct Agent launcher.
- Ensure the Agent can receive one selected image or an explicitly reviewed multi-image attachment.
- Add attachment thumbnails in the thread and generated/edited image result cards.
- Route AI Erase, tone changes and future supported editing actions through one Agent request/review/result lifecycle.
- Add the generic result-review state with before/after slider, retry, save-new-version and share.
- Keep local/Colab processing approval visible at the point of the action; never send a private image to a cloud provider as a side effect of chat.

**Exit:** the user can select a photo, open Aura Agent, request an edit conversationally, inspect the result, retry, save a separate version and share it without navigating to a standalone editing destination.

### Wave 2 — viewer, albums and provider controls

- Implement viewer zoom/pan/double-tap while preserving swipe navigation.
- Add Room-backed custom album metadata and membership, with transactional create/rename/delete/add/remove and recoverable behavior.
- Consolidate provider status/configuration for supported providers. Do not show LocalDream as ready until an actual local provider adapter and compatible model lifecycle exist.
- Add a global processing preference (Auto, On-device only, Online only) with per-operation confirmation before any external photo upload.
- Add settings for cache management and appearance, and verify status/permission guidance against Android's actual grants.

**Exit:** gallery, viewer, album and provider workflows survive process restart; cloud processing never occurs without explicit user approval; custom albums never duplicate source media.

### Wave 3 — Generation Intelligence advanced features

- Add first-party job/parent provenance where Aura owns the generation workflow.
- Design and version a dedicated fictional-character descriptor pipeline.
- Implement candidate-only automatic matching and relationship proposals; do not auto-merge.
- Extend video indexing into scene-change/keyframe continuity with bounded compute/storage and cancellation.
- Create labelled evaluation data and publish quality/false-merge/false-split evidence before enabling automatic suggestions by default.

**Exit:** user corrections are reversible; personal People/face recognition remains isolated; no automatic identity claims are made without accepted evaluation evidence.

### Wave 4 — device, privacy and release acceptance

- Complete API 33/34/36 interactive permission testing and representative physical-device testing.
- Run repeatable library scroll/performance tests against 1,000 or more real media items.
- Measure Local Agent and LaMa startup, inference, peak memory, thermal behavior, cancellation and recovery on supported device classes.
- Validate AI Erase quality on a labelled real-photo set and validate tone/crop/EXIF/alpha/restore behavior across varied source formats.
- Complete security review for local Room data, media-derived embeddings, app backups, cached model files, diagnostic exports and provider credentials. Room/embedding encryption-at-rest is not assumed from app-private storage alone.
- Complete accessibility, screen-size and landscape acceptance.
- Validate the signed-release workflow with protected signing secrets and a reviewed version tag.

**Exit:** every release gate has a reproducible log, device/API identity, source SHA, build artifact identity, test outcome and reviewer sign-off.

## 7. Build and validation commands

Use JDK 17 and the checked-in Gradle wrapper.

Local checks:

    ./gradlew --no-daemon :app:check :app:testDebugUnitTest :app:lint

Build APKs:

    ./gradlew --no-daemon :app:assembleDebug
    ./gradlew --no-daemon :app:assembleRelease

ARM64-only debug APK:

    ./gradlew --no-daemon -PauraAbiFilters=arm64-v8a :app:assembleDebug

Connected instrumentation (requires a configured emulator/device):

    ./gradlew --no-daemon :app:connectedDebugAndroidTest

Expected universal debug APK path:

    app/build/outputs/apk/debug/app-debug.apk

The verify workflow separately builds the minified release APK as an unsigned R8/package validation. The tag-triggered signed-release workflow requires all four repository secrets:
- `AURA_RELEASE_KEYSTORE_BASE64`
- `AURA_RELEASE_STORE_PASSWORD`
- `AURA_RELEASE_KEY_ALIAS`
- `AURA_RELEASE_KEY_PASSWORD`

Before distribution, verify that the release artifact is signed with the expected application identity and version. Do not treat an unsigned verify-job APK as a distributable release.

For physical-device scrolling, follow [DEVICE_PERFORMANCE_VALIDATION.md](DEVICE_PERFORMANCE_VALIDATION.md). Its target remains at least 95% of sampled Library frames within 16 ms while scrolling at least 1,000 real media items, with a warm-up and at least three measured passes.

## 8. Final release checklist

- [x] Latest reviewed source SHA has a matching green CI run (#406).
- [x] Kotlin source-integrity, compile, tests and lint pass on the reviewed SHA.
- [x] Universal and ARM64 debug APK artifacts are produced and validated.
- [x] Minified release APK builds and Room v14/v7 schema validation passes.
- [x] Room migration instrumentation and API 34/36 connected instrumentation pass in CI.
- [ ] Agreed bottom-navigation/FAB design is implemented.
- [ ] Agent owns the conversational edit/attachment/result-review lifecycle.
- [ ] Viewer zoom/pan and custom album CRUD are implemented and tested.
- [ ] Provider manager and global processing policy are implemented with explicit upload consent.
- [ ] Physical API 33/34/36 permission acceptance is recorded.
- [ ] 1,000+ item physical-device performance target passes.
- [ ] Local model, AI Erase and recognition quality/device budgets pass.
- [ ] Generation Intelligence advanced matching is labelled, evaluated and safely gated (or explicitly scoped to a later release).
- [ ] Privacy, encryption-at-rest, accessibility and responsive reviews are signed off.
- [ ] Signed release workflow passes on a reviewed version tag.

## 9. Source-of-truth references

- Current main source: https://github.com/samredwings/Aura-AI-Gallery/tree/main
- Historical reviewed commit (11 December): https://github.com/samredwings/Aura-AI-Gallery/commit/a835d16876286d91709f24572d802f2d96a52533
- Matching green CI: https://github.com/samredwings/Aura-AI-Gallery/actions/runs/48819649716
- Project roadmap: [ROADMAP.md](../ROADMAP.md)
- Architecture and milestone plan: [PROJECT_PLAN.md](PROJECT_PLAN.md)
- Generation Intelligence scope: [GENERATION_INTELLIGENCE.md](GENERATION_INTELLIGENCE.md)
- Agent/AI Erase behavior: [LOCAL_AGENT.md](LOCAL_AGENT.md)
- Physical-device validation: [DEVICE_PERFORMANCE_VALIDATION.md](DEVICE_PERFORMANCE_VALIDATION.md)
- Release signing: [RELEASE_SIGNING.md](RELEASE_SIGNING.md)
