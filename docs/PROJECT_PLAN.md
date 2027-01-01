# Aura AI Gallery — Project Plan

**Plan refreshed:** 31 December 2026
**Product:** Android phone gallery, application ID ai.sakana.aura.gallery
**Source of truth:** the repository's main branch
**Product priority:** local gallery and on-device recognition first; cloud integrations are optional and parked.

## 1. Product direction

Aura is a device-first gallery for real photos and videos. MediaStore and Android Photo Picker are the source of media URIs; Room stores app-owned metadata, review state, edit history, recognition features, AI Sets, People groups, local-agent skills/messages and media-version history.

The product priority is:

1. Real media access and a reliable, permission-aware gallery.
2. On-device visual/scene suggestions, user-managed AI Sets and repeated-person suggestions.
3. Exact/similar duplicate review, non-destructive editing and export.
4. Local agent and AI-assisted editing workflows, followed by quality and device hardening.
5. Optional cloud integrations only when the local experience is complete and provider behavior can be verified.

Cloud services are not a prerequisite for browsing, recognition or editing. The cloud, MEGA and TeraBox feature flags are disabled. The project does not claim that real provider backup or sync is available.

## 2. Active repository and build baseline

Use GitHub `main` as the source-of-truth branch. This project integrates directly on `main`; do not create task branches for routine repair work. Keep commits scoped, test changes and verify the pushed commit's workflows.

| Area | Current configuration |
|---|---|
| Application ID / namespace | ai.sakana.aura.gallery |
| Gradle module | One :app module |
| Android SDK | minSdk 26; compileSdk 36; targetSdk 36 |
| Java | 17 source, target and Kotlin JVM bytecode |
| Gradle wrapper | 8.13 |
| Android Gradle Plugin | 8.13.2 |
| Kotlin / KSP | 2.3.20 / 2.3.12 |
| Hilt | 2.58 |
| Room | 2.8.5, schema export enabled |
| Compose BOM | 2026.06.00 |
| Coil | 3.0.4 |
| Scene model runtime | MediaPipe Tasks Vision 1.1.1 |
| Face model runtime | ONNX Runtime Android 1.32.0 |
| Local text model runtime | LiteRT-LM 0.20.1 (Qwen3.5 0.8B) |
| CI JDK | Temurin 21 (Java/Kotlin bytecode target remains 17) |

Pinned versions are maintained in gradle/libs.versions.toml. The build downloads the MobileNet V3 scene model and SFace face model when needed and checks their configured SHA-256 values before use in the app assets. The binary model files are not source-controlled. The KSP processor path includes kotlin-metadata-jvm 2.4.21 as a compatibility bridge for LiteRT-LM dependency metadata; revalidate it when upgrading the toolchain.

## Current delivery checkpoint — 31 December 2026

Current source checkpoint: [`c12f85449db92da4f8d433a1e4a654af081e6c65`](https://github.com/samredwings/Aura-AI-Gallery/commit/c12f85449db92da4f8d433a1e4a654af081e6c65), the merge commit for PR #30. Android verification run [#52177442064](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52177442064) and supply-chain run [#52177442132](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52177442132) passed on that exact SHA. The earlier dependency-verification failures on PR #29 were resolved by adding the `io.netty:netty-parent:4.1.137.Final` POM checksum and a regression assertion. Physical-device inference, outbound network capture, live provider use and signed release remain distinct acceptance gates.
- Latest Android source checkpoint: [b9ca725](https://github.com/samredwings/Aura-AI-Gallery/commit/b9ca725705dcc96e96ab975a01315f1116f0262f). Android verification [run #1019](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52891763524) passed on this exact source, including main verify and API 33/34/36 instrumentation; API 35 migration/permission instrumentation runs in the main verify job.
- Responsive navigation selects bottom bar below 600dp, rail at 600–839dp and expanded rail from 840dp. Nested Explore destinations retain Explore selection; destination saveable state is keyed by rememberSaveableStateHolder.
- Workflow-only commits [f81aa382](https://github.com/samredwings/Aura-AI-Gallery/commit/f81aa382891b273f7be9c03fbaaa385e5f40576b) and [c5901773](https://github.com/samredwings/Aura-AI-Gallery/commit/c5901773f1867fc8f55113ed12f17cec11c83592) close direct-main bypasses for Compose string-diff validation and supply-chain dependency/license/vulnerability delta policy.
- Android run [#1023](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52900612480) and supply-chain run [#311](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52900612477) were in progress. In #311, base checkout succeeded and base SBOM/OSV comparison was running. These gates remain unverified until both runs finish.
- Older supply-chain run #309 completed its current scan but skipped base/delta steps, which were previously PR-only.
- Main remains unprotected and has no rulesets. Current tag/release lists are empty; signed release workflow execution is still required.
- Remaining acceptance includes physical-device performance/memory/thermal, interactive permissions, qualifying-device Qwen/Agent lifecycle, labelled recognition/edit quality, live Colab/Hugging Face providers, ONNX outbound capture, accessibility/localization, second-device restore and signed APK/AAB verification.

See the [31 December full re-audit](audits/RE_AUDIT_2026-12-31.md) for findings and the remaining backlog.

## 3. Architecture and data ownership

The application remains a single Android module, organized around these boundaries:

- Presentation: Compose screens, navigation, ViewModels, UI state and explicit user actions.
- Domain: recognition/grouping rules, editing rules, agent action policy and repository contracts.
- Data: MediaStore/Photo Picker access, Room persistence, model runtimes, deduplication, export and local model download.
- Platform/application: Android permissions, Hilt wiring, WorkManager jobs, diagnostics and application lifecycle.

Keep original media immutable. Edits, AI Erase outputs and other generated results are separate derivatives. Use content URIs and stable MediaStore identity rather than filename or drawable-based identity. Do not introduce destructive Room fallbacks. Keep biometric features and media-derived embeddings on-device; never send private media, content URIs or library metadata to external search.

Scene similarity and face identity are separate signals. Scene vectors describe broad visual content and can connect photos/video frames from related settings. Face embeddings are biometric features that support repeated-person suggestions. Neither signal is proof of identity or a confirmed AI Set until the user reviews and saves the result. Generation Intelligence is a third, separate pipeline: it relates generated assets through provenance, parent/job lineage and future versioned visual descriptors without reusing personal face embeddings as fictional-character identity.

## 4. Persistence and schema

The current Room database version is 21. The checked-in schema exports include:

- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/7.json — authentic historical v7 baseline used by migration tests.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/11.json — historical source for the v11→v12 Generation Intelligence migration.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/12.json — historical source for the v12→v13 pending-action migration.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/13.json — historical source for the v13→v14 character-reference migration.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/14.json — historical source for the v14→v15 attachment/edit-job migration.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/15.json — historical source for the v15→v16 Agent-memory migration.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/16.json — migration source for v16→v17.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/17.json — migration source for v17→v18.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/18.json — migration source for v18→v19.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/19.json — migration source for v19→v20.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/20.json — migration source for v20→v21.
- app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/21.json — authoritative current schema.

The current schema contains the original media/recognition/editing tables plus Generation Intelligence persistence, the Local Agent approval queue and memories, user-selected character references, durable edit jobs, custom album/membership records and the operation-job ledger. Schema v18 separates Aura-only trash state from nullable Android MediaStore trash state while preserving legacy Aura-only recovery items; v19 restores the edit-job table for the connected Agent workflow, v20 adds custom albums, and v21 adds durable operation history.

The migration chain preserves the historical progression through v21. The v7-to-v8 migration includes the SHA-256 and perceptual-hash columns and indices, the edit_history table, video-frame scene metadata and person-cluster schema. Later migrations add recognition progress, media versions/agent skills, local Agent message history, Generation Intelligence tables, durable pending actions, character references, message attachment references and Agent memories. Migration 16→17 drops the unused edit-job table, 17→18 adds separate Aura/system trash flags, 18→19 restores a durable Agent edit-job lifecycle, 19→20 adds custom albums and membership rows, and 20→21 adds the Room-backed operation-job ledger. Instrumentation coverage includes the historical v7 baseline and migration tests through v21.
Do not hand-edit an exported schema. Generate it with the configured KSP task, inspect the diff, commit the authoritative JSON, and rely on CI's schema-drift check to reject uncommitted generated changes.

## 5. Current implementation by area

| Area | Implemented | Still requires acceptance |
|---|---|---|
| Gallery / M1 | MediaStore photos and videos, Photo Picker import, albums, favourites, recently deleted, media viewer, permission-aware cache visibility | API 33/34/36 permission matrix; physical-device scroll and memory targets |
| Scene recognition / M2 | MobileNet V3 embeddings for photos and sampled video frames; normalized vectors; visual-similarity suggestions; saved AI Sets and membership actions | Labelled library precision/recall and device/model-quality evaluation |
| People / M2 | ML Kit face detection, landmark alignment, SFace embeddings, candidate clustering; save/rename/merge/split/remove People groups | Identity clustering threshold calibration, labelled precision/recall and representative-device evaluation |
| Deduplication / M3 | SHA-256 exact duplicates, dHash similar-photo candidates, LSH/Hamming filtering, review UI and recoverable trash actions | Real-library performance and complete review/restore acceptance |
| Tone editor / M3 | Room edit history, named presets, preview/export ColorMatrix, rotation/crop export options, JPEG quality/folder preferences and a progress sheet | End-to-end MediaStore export/revert and metadata preservation across varied images |
| Local Agent / M5 | Qwen3.5 0.8B local CPU chat, bounded action allowlist, locally persisted chat, skill import, continuation-shot suggestions, trash/restore actions, RAM/app-heap/64-bit-ABI model gates | Real-device inference/memory/thermal validation and labelled sequence evaluation |
| Generation Intelligence / M6 | Room v12 foundation, extended in v14 and retained in the current v21 schema; bounded ComfyUI/Automatic1111 PNG metadata import, prompt fingerprinting without raw prompt retention, explicit trust review, user-managed fictional-character groups, manual confirmed lineage/relationships, primary/supporting reference links, Smart Collections and bounded user-triggered video keyframe scene-feature indexing | More metadata formats, first-party generation-job capture, dedicated character descriptor model, automatic changed-face character matching and relationship proposals, automatic video scene-change/character continuity, richer collection search/timeline controls, labelled accuracy/privacy/security/device evaluation |
| AI Erase / M5 | Manual masks, on-device OCR preselection, explicit local LaMa or Colab GPU inpainting, encrypted Colab credentials, 15 MiB upload bounds, mask-aligned response validation, separate MediaStore derivative and Room version metadata | Live Colab runtime smoke test, real-photo quality benchmark, and physical-device inference/memory/thermal validation |
| Cloud / M4 | Dependencies and disabled UI gates exist; no provider-backed backup/sync is accepted as shipped | Provider auth, secure credential storage, idempotent upload, recovery and real-account tests |

### Recognition details

Scene features use MediaPipe Image Embedder with MobileNet V3 Small float32. Videos are sampled at at most three evenly spaced timestamps; frame vectors are averaged and normalized. Initial analysis skips videos above 500 MB or ten minutes. These expected skips are counted separately from inference failures so they do not cause background retries. Recognition progress writes are throttled to every fifth item and the final item to reduce Room and WorkManager churn. Face detection uses ML Kit; faces at least 48 pixels on each bounding-box edge are aligned from five landmarks to the SFace 112×112 input and embedded with the quantized SFace ONNX model. Repeated-person grouping uses a local similarity candidate stage; it rejects clusters that would contain multiple face observations from the same media item. People suggestions remain user-reviewed.

The configured similarity thresholds are engineering defaults, not validated product accuracy figures. Do not publish recognition precision, recall or identity claims without a labelled evaluation set.

### Local agent and editing details

The local agent uses Qwen3.5 0.8B through LiteRT-LM on CPU. Its native tool calls are parsed through an explicit action allowlist and field/payload bounds; arbitrary generated code, shell execution and plugin execution are not supported. Skill files are Markdown/text guidance and are treated as untrusted reference material. For text/watermark removal prompts, on-device OCR identifies candidate regions for user review; object removal remains brush-mask driven. The Editor AI Tools tab routes object and text removal into AI Erase. The user chooses local LaMa or explicitly sends the selected image/reviewed mask to their configured Colab GPU bridge; both paths create a separate edited copy and version record. Qwen3.5 chat and LaMa image editing are separate model downloads; installing the chat model does not install or configure the image-editing model. Canvas extension is not supported by LaMa and needs a separate generative model.

Local model availability is screened before download and inference using device-wide RAM, Android's per-app heap class and supported ABIs. Qwen3.5 requires at least 4,096 MiB total RAM / 256 MiB app heap; LaMa requires 3,072 MiB / 192 MiB. Both require `arm64-v8a` or `x86_64`. Unknown RAM and devices without a matching 64-bit ABI are rejected with a user-facing explanation. These static floors are eligibility heuristics, not a device-performance certification; memory pressure, thermals, model initialization and inference still need physical-device validation. See [model device compatibility](MODEL_DEVICE_COMPATIBILITY.md).

## 6. Milestones and exit gates

### M1 — Real gallery and media access
**Implementation:** in place.
**Acceptance:** open until the API 33/34/36 matrix and representative physical-device performance test pass. The API 35 emulator has exercised permission transitions, but an emulator is not a substitute for device performance.

### M2 — On-device recognition and user-managed groups
**Implementation:** scene embeddings, video-frame analysis, face detection, SFace embeddings, scene suggestions, People suggestions and user correction actions are present.
**Acceptance:** open until scene/person suggestions have precision/recall evaluation on a labelled real library and behavior is verified across supported device classes.

### M3 — Duplicates, editing and export
**Implementation:** exact/similar duplicate scans, reversible review actions, Room edit history and non-destructive export are implemented. Pixel-level instrumentation proves the tone renderer creates a derivative and does not mutate its source.
**Acceptance:** open until the complete MediaStore export/revert workflow proves the derivative is visible and the original bytes/pixels remain unchanged.

### M4 — Optional cloud
**Status:** parked / not started. Cloud provider integrations must not delay M1–M3 or be implied by UI placeholders. Real OAuth, provider upload/download and account-level tests are required before this milestone can be marked in progress.

### M5 — Local agent and production hardening
**Implementation:** local agent, skill guidance, continuation suggestions, recoverable trash/restore, AI Erase and Room-backed media/chat versioning are present.
**Acceptance:** open for model quality, accessibility, security, dependency, performance, memory and install/update reviews.

### M6 — Generation Intelligence (initial workflow implemented; staged)
**Implemented:** the Generation Intelligence Room tables introduced in v12 and extended in v14, a validated repository, bounded ComfyUI/Automatic1111 metadata import from PNG tEXt/iTXt, prompt fingerprinting without raw prompt retention, explicit metadata-trust confirmation, user-managed fictional-character groups, manually confirmed parent/variation/continuation relationships, primary/supporting reference links, Smart Collections views reachable from Albums and Explore, and bounded user-triggered video keyframe scene-feature indexing.
**Still open:** more generator formats; direct first-party `AURA_JOB` capture (there is no generation-job API yet); dedicated subject descriptor model; automatic face-changing character matches and relationship proposals; automatic video scene-change/character continuity; richer search/timeline/bulk controls; labelled quality evaluation. The current bounded video index is scene-context extraction only, not character continuity. Do not use personal SFace identity embeddings as fictional-character matching. See [Generation Intelligence](GENERATION_INTELLIGENCE.md) and the [11 December build completion guide](BUILD_COMPLETION_GUIDE_2026-12-11.md).
**Acceptance:** model/license review, labelled changed-face evaluation, false-merge/false-split metrics, reversible user corrections, privacy/security review and physical-device memory/thermal/performance evidence.

A screen, progress indicator or successful compile is not by itself milestone acceptance. Every exit criterion must have concrete evidence.

## 7. Build, CI and delivery

### Historical verified source revision (11 December 2026)

The source revision checked for the original 11 December plan update was [`a835d16876286d91709f24572d802f2d96a52533`](https://github.com/samredwings/Aura-AI-Gallery/commit/a835d16876286d91709f24572d802f2d96a52533). Its matching [Android verification run #406](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/48819649716) completed successfully on that exact SHA.

All three jobs passed on that historical source revision:

- `verify`: Gradle wrapper, benchmark fixtures, Kotlin source integrity, compile/tests/lint, universal debug APK, minified release APK, generated Android version, Room schemas v15, v18 and v7, schema-drift check, API 35 Room migration instrumentation, universal artifact upload, and ARM64-only debug APK ZIP/signature/alignment/ABI validation and upload.
- Android API 34 instrumentation.
- Android API 36 instrumentation.

At the historical 11 December checkpoint, the toolchain was JDK 17 and Room v17. At the 15 December checkpoint below, the toolchain was JDK 21 in CI, Gradle 8.13, AGP 8.13.2, Kotlin 2.3.20/KSP 2.3.12, compile/target SDK 36, Room v18 and LiteRT-LM 0.20.1. The current 29 December checkpoint is recorded above.

### Historical repository checkpoint (15 December 2026)

At that checkpoint, GitHub `main` was at merge commit `496a0ffaea4ca0e00689bd0dacdbfe34675a2b8f` from PR #22. Main-push Android run [#568](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/49516662126) for that commit was cancelled. PR #22 run [#565](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/49512092927) passed on its PR head `e02a9fe`, not on the merge commit.

Room was version 18. The v16→v17 migration removes the unused `agent_edit_jobs` table and is covered by `AuraGalleryDatabaseMigrationTest.migration16To17_dropsUnwiredAgentEditJobsAndPreservesGalleryAndAgentMemory`. PR #23 enabled the existing universal and ARM64 debug APK artifacts for pull-request runs with 14-day retention.

### Local verification

Run from the repository root:

    ./gradlew --no-daemon :app:check :app:testDebugUnitTest :app:lint
    ./gradlew --no-daemon :app:assembleDebug
    ./gradlew --no-daemon :app:assembleRelease

For an ARM64-only phone package:

    ./gradlew --no-daemon -PauraAbiFilters=arm64-v8a :app:assembleDebug

The standard debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. The standard release task is minified but unsigned unless signing values are configured in the local Gradle environment.

### Release signing

The separate tag-triggered workflow in `.github/workflows/release.yml` requires repository secrets `AURA_RELEASE_KEYSTORE_BASE64`, `AURA_RELEASE_STORE_PASSWORD`, `AURA_RELEASE_KEY_ALIAS` and `AURA_RELEASE_KEY_PASSWORD`. A green main-push verify run is not proof that a signed release was published. Before declaring store-ready, validate the protected secrets, create a reviewed version tag matching the workflow's `v*` pattern, confirm the signing/publishing run succeeds, and verify the resulting artifact/signature. See [Release signing](RELEASE_SIGNING.md).

### Acceptance boundary

Run #406 is a successful automated build and emulator verification result for its exact source SHA. It does not close physical-device performance, interactive API 33/34/36 permission acceptance, labelled recognition or editing quality, live Colab behavior, accessibility, or signed publication. Track those gates in [DEVICE_PERFORMANCE_VALIDATION.md](DEVICE_PERFORMANCE_VALIDATION.md), [ROADMAP.md](../ROADMAP.md), and the [11 December build completion guide](BUILD_COMPLETION_GUIDE_2026-12-11.md).

## 8. Privacy, safety and non-goals

- Keep source media and recognition embeddings on-device.
- Never log or commit private media, model tokens, OAuth credentials, API keys or release keystores.
- External search sends only a user-approved query, never an image or local file reference.
- Agent trash actions require explicit user intent; the agent does not expose permanent deletion.
- Skills are parsed as reference text, not executed as code.
- Cloud backup, automatic identity naming, general prompt-driven image generation and unvalidated claims of recognition accuracy are not current product capabilities.

## 9. Working agreement

1. Inspect main source and tests before changing behavior.
2. Add focused regression tests for behavior changes and run the relevant Gradle checks.
3. Update this plan, README and ROADMAP when implementation status changes.
4. Commit and push completed work directly to main; do not create a feature branch for routine work.
5. Verify the published commit and workflow status before reporting completion.
6. Use status labels consistently: not started, in progress, blocked, or done with evidence.


## NCNN Vision Engine (M7)

NCNN is an optional, additive runtime for selected on-device computer-vision and image-enhancement models. It does not replace the existing LiteRT-LM Local Agent, MediaPipe scene embeddings, ML Kit face detection/OCR or ONNX Runtime face/inpainting paths.

The detailed and authoritative phased plan is [NCNN_UPGRADE_BLUEPRINT.md](NCNN_UPGRADE_BLUEPRINT.md). Its first committed slice is the pure Kotlin execution policy in `data/vision/ncnn/NcnnExecutionPolicy.kt`, with JVM tests. This layer checks native-runtime availability, per-model ABI/RAM/app-heap requirements, and selects Vulkan only when the native NCNN probe reports it ready; CPU remains the fallback.

The official Tencent NCNN 20261020 Android Vulkan package is pinned by SHA-256 in Gradle. Source also contains a lazy runtime manager/probe, per-model RAM/heap/ABI policy, an empty model catalog with source/weight-license and redistribution gates, and model manager/installer/download-worker foundations with artifact integrity checks. NCNN binaries remain build-downloaded, not source-controlled. The catalog is intentionally empty: no model weights are registered, no inference session is exposed and no user-facing NCNN feature is enabled. Physical ARM64/Vulkan, thermal and model-quality acceptance remain open. See the [NCNN upgrade blueprint](NCNN_UPGRADE_BLUEPRINT.md).
