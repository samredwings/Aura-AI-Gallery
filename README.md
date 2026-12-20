# Aura AI Gallery — Android

Aura AI Gallery is a phone-first Android gallery for device photos and videos. The Android app is the product and the source of truth for the media catalogue. Media is read through MediaStore or selected with Android Photo Picker; recognition and editing workflows are designed to keep source media on the device.

- Application ID: ai.sakana.aura.gallery
- Repository: samredwings/Aura-AI-Gallery
- Active branch: main
- Minimum Android: API 26
- Compile SDK / target SDK: 36 / 36
- Build toolchain: Gradle 8.13, AGP 8.13.2, JDK 17, Kotlin 2.3.20, KSP 2.3.12

## Repository status — 15 December 2026

The project uses one review branch per task, keeps that task's commits together, and merges completed work to GitHub `main`. The current main checkpoint for this update is [`496a0ffaea4ca0e00689bd0dacdbfe34675a2b8f`](https://github.com/samredwings/Aura-AI-Gallery/commit/496a0ffaea4ca0e00689bd0dacdbfe34675a2b8f), produced by merged PR #22. Main-push Android verification run [#568](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/49516662126) for that merge commit was cancelled. PR #22 run [#565](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/49512092927) passed on its head commit `e02a9fe`, but that is not a completed run for merge commit `496a0ff`; the current change's PR run remains the acceptance gate.

Historical local verification on the 13 December source checkpoint `2eddfcdc`: 501 debug unit tests and 501 release unit tests passed; 57/57 connected Android instrumentation tests passed on an Android 15/API 35 emulator; Android lint, `:app:check`, debug/release APK assembly and release AAB assembly passed. These results do not verify the later `496a0ff` merge commit. The 1,001-item emulator scroll benchmark did **not** meet the 95%-within-16-ms acceptance target; see [the dated benchmark evidence](docs/performance/scrolling-1000-items-2026-12-13.md). Physical-device performance and API 33/34/36 interactive permission acceptance remain open.

See the [13 December re-audit](docs/audits/RE_AUDIT_2026-12-13.md), the [build completion guide](docs/BUILD_COMPLETION_GUIDE_2026-12-11.md), and the [device performance validation record](docs/DEVICE_PERFORMANCE_VALIDATION.md) for the current gap list and evidence.

## Signed releases

Version tags matching `v*` trigger the signed-release workflow. Configure GitHub Actions secrets `AURA_RELEASE_KEYSTORE_BASE64`, `AURA_RELEASE_STORE_PASSWORD`, `AURA_RELEASE_KEY_ALIAS`, and `AURA_RELEASE_KEY_PASSWORD` before creating a release tag. The main-push verification workflow continues to build unsigned release APKs for minification checks only.

## What is implemented

- Real photo and video library backed by MediaStore, with Android Photo Picker import, albums, favourites, media viewing and recently deleted/recovery flows.
- Permission-aware media access, including Android 14+ partial photo/video selection and hiding cached media when all media permissions are revoked.
- On-device scene feature extraction for photos and sampled video frames; visual similarity clusters are presented as suggestions and can be reviewed into user-managed AI Sets.
- On-device face detection plus aligned SFace face embeddings. Candidate repeated-person groups are suggestions; users can save, rename, merge, split or remove saved People groups.
- Room-backed Generation Intelligence: bounded ComfyUI/Automatic1111 PNG metadata import with unverified-by-default trust, user-managed fictional-character groups, manual confirmed lineage/relationships, and Smart Collections views in Albums/Explore. A bounded, user-triggered video keyframe feature index is also available; automatic changed-face character matching and cross-video character continuity remain future work.
- Exact duplicate detection using SHA-256 and similar-photo candidate grouping using perceptual hashes, Hamming distance and locality-sensitive hashing. Optimize can permanently delete reviewed MediaStore-backed duplicate copies only after Aura confirmation and Android system approval; Photo Picker/app-private URIs are not eligible for this path.
- Non-destructive tone editing with Room-backed edit history, named presets and a per-photo **Version history** panel in the media viewer. Restore a saved derivative as another new MediaStore copy; the original and previously saved versions remain unchanged. Transparent sources retain alpha through PNG output, and opaque sources use JPEG.
- Aura Local Agent with a local Qwen3.5 0.8B chat and native function-calling model, message-bubble chat UI, bounded structured actions, locally stored chat history and Markdown/text skill guidance. Model eligibility is gated by device RAM, app heap and 64-bit ABI before download or inference; cached model files are SHA-256-verified before runtime use.
- Optional Google Colab GPU bridge setup in Aura Agent, with an authenticated HTTPS health handshake, encrypted local token storage, a user-owned SDXL inpainting notebook and a bounded multipart Android client. AI Erase now offers an explicit **On-device** or **Colab GPU** engine choice. Cloud execution sends only the selected image and reviewed mask after the user starts the action; each upload is capped at 15 MiB, returned dimensions must match the reviewed-mask geometry, and remote failures do not silently fall back to local inference.
- AI Erase with a separate local LaMa inpainting model, manual masks, on-device OCR-assisted text/watermark region selection and separate edited versions. Both local and Colab results are saved as new MediaStore derivatives with Room version metadata; the source image is never overwritten. Canvas extension still requires a separate generative image model. Local model eligibility has explicit RAM, app-heap and ABI rules.
- AI Video Editor with text-body removal/replacement, frame-wise mask tracking and inpainting, lighting correction, restore, enhance and 2× upscale through the configured Colab processing path. The current tracker is optical-flow-assisted; scene cuts/occlusion can cause drift, frame-wise inpainting can flicker, and lighting uses OpenCV correction rather than a learned relighting model. Real Colab GPU quality acceptance remains open.
- Password-encrypted local Room database export/restore from Settings. This saves Aura metadata and state, not original photos/videos. Cloud backup/provider sync remains intentionally parked.
- Diagnostic and performance measurement hooks, an API 35 migration-test workflow, and a repeatable device scroll benchmark script.

Initial scene recognition samples at most three evenly spaced frames per eligible video, skips videos above 500 MB or ten minutes, and throttles persisted progress updates. A separate resumable keyframe feature index processes batches of up to 100 video URIs and persists its last completed URI. Videos outside initial-analysis limits are reported as skipped rather than retried as failures.

These capabilities do not mean that every acceptance gate is closed. Scene/person clustering accuracy, AI Erase and video-edit quality on labelled real samples, Colab GPU integration, the full export/revert workflow, API 33/34/36 interactive permission acceptance and representative physical-device performance remain open. The December 13 emulator scroll run failed its 95% frame-time gate and is not treated as physical-device evidence. Cloud backup is intentionally parked; local encrypted database backup is available, cloud provider flags remain disabled, and local gallery/recognition must not depend on accounts.

## Android AI runtime direction

Aura's Android-first runtime decisions are documented in [Android AI Runtime Architecture](docs/ANDROID_AI_RUNTIME_ARCHITECTURE.md). LiteRT-LM remains the local chat runtime; LiteRT CompiledModel is a candidate for supported on-device vision models; NCNN is already packaged but still needs a real model-session feature; ONNX/LaMa remains the current local inpainting path. LiteLLM is an optional server-side gateway for supported cloud APIs, not an Android editing runtime. Image/video operations are capability- and provider-specific, and remote processing requires explicit consent.

## Build and verify

Use JDK 17 and the checked-in Gradle wrapper from the repository root:

    ./gradlew --no-daemon :app:check :app:testDebugUnitTest :app:lint
    ./gradlew --no-daemon :app:assembleDebug
    ./gradlew --no-daemon :app:assembleRelease

The default debug APK is written to app/build/outputs/apk/debug/app-debug.apk and includes arm64-v8a, armeabi-v7a, and x86_64 native libraries. To build only for an arm64 phone, run `./gradlew --no-daemon -PauraAbiFilters=arm64-v8a :app:assembleDebug`. The release build is minified; it is unsigned unless all four local release-signing environment values are configured as described in [Release signing](docs/RELEASE_SIGNING.md).

GitHub Actions runs the compile/test/lint and universal APK builds, checks the generated Android version, verifies checked-in Room schemas v15, v18 and v7, rejects schema drift, and runs the full connected instrumentation suite on API 35 plus a serialized API 34/36 compatibility matrix. API 33 permission-policy behavior is covered by the main unit suite; its emulator instrumentation is not currently a reliable CI gate. Interactive permission acceptance and physical-device performance remain open. CI preserves and uploads the universal debug APK (`aura-gallery-universal-debug-apk-<run-number>`) before rebuilding the smaller ARM64-only package. It then checks the ARM64 package's ZIP integrity, APK signature, ZIP alignment, and ABI contents and uploads it as `aura-gallery-arm64-debug-apk-<run-number>`. Both artifacts are retained for 14 days on pull-request runs and pushes to main. Download the universal artifact for arm64-v8a, armeabi-v7a, or x86_64 devices; download the ARM64-only artifact for arm64-v8a phones when the smaller package is preferred. Each Actions artifact is a ZIP containing the named APK.

The current Room database version is 18. The authoritative exports are app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/7.json and 18.json; v15–v17 are retained as migration sources. Version 14→15 added Agent message attachment references and a draft edit-job table, 15→16 added local Agent memories, 16→17 removed the unused edit-job table, and 17→18 separated Aura-only recovery from Android MediaStore trash while preserving existing recovery items and timestamps. Earlier v13→14 adds user-selected character references, v12→13 adds pending Agent actions, and v11→12 adds Generation Intelligence persistence. The Local Agent stores unapproved tool proposals locally, restores them after process restart, and never dispatches them until the user explicitly approves the review card. Approval atomically consumes the queue before execution so a restored or repeated callback cannot replay it automatically. Do not replace the repository's v7 export with a separately uploaded placeholder schema file; CI validates the authentic tracked v7 baseline and schema v18 generated from current source.

## Documentation

- [Build completion guide](docs/BUILD_COMPLETION_GUIDE_2026-12-11.md) — latest-source audit, successful CI evidence, remaining product gaps and release checklist.
- [Premium upgrade execution plan](docs/PREMIUM_UPGRADE_ROADMAP_2026-12-12.md) — premium S0–S4 sequence, source-audit reconciliation, validation evidence and remaining acceptance gates.
- [Project plan](docs/PROJECT_PLAN.md) — architecture, baseline, milestones and release gates.
- [Roadmap](ROADMAP.md) — implementation checklist, benchmark data and status.
- [NCNN Vision Engine Upgrade Blueprint](docs/NCNN_UPGRADE_BLUEPRINT.md) — phased plan, native runtime architecture, model governance, device benchmarks and acceptance gates.
- [Physical-device performance validation](docs/DEVICE_PERFORMANCE_VALIDATION.md) — repeatable ADB benchmark procedure and evidence requirements.
- [Local Agent and AI Erase](docs/LOCAL_AGENT.md) — model setup, supported actions, safety boundaries and workflows.
- [Model device compatibility](docs/MODEL_DEVICE_COMPATIBILITY.md) — RAM/heap/ABI gates and validation limits.
- [Google Colab GPU Bridge](docs/GOOGLE_COLAB_GPU_BRIDGE.md) — personal Colab setup, API contract, connection security and current integration scope.
- [Recognition models](docs/RECOGNITION_MODEL.md) — personal scene and face model provenance, preprocessing and validation limits.
- [Generation Intelligence](docs/GENERATION_INTELLIGENCE.md) — supported PNG generator metadata, trust review, fictional-character groups, manual lineage, Smart Collections and remaining recognition work.
- [Release signing](docs/RELEASE_SIGNING.md) — local signing configuration and the tag-triggered signed GitHub release workflow.
- [Historical build review](docs/archive/BUILD_REVIEW_2026-11-19.md) — the 19 November snapshot only.
- [Archived handoff and build records](docs/archive/) — historical provenance only, not current ownership maps or implementation checklists.

Model binaries are downloaded or generated during the build/runtime flow and verified against pinned SHA-256 values where configured; they are not committed as large binaries. The bundled font and model license notices remain under app/src/main/assets.


## 11 December 2026 verification update

Historical 11 December source checkpoint: `a835d16876286d91709f24572d802f2d96a52533`; Android verification run #406 passed on that exact commit. The current source checkpoint and pending CI state are recorded at the top of this README and in the 13 December re-audit. The change improves rotated crop-preview geometry, reports recognition-work stages, makes newly saved edit derivatives open reliably before MediaStore refresh catches up, tightens lifecycle/permission refresh handling and improves People/Agent progress presentation. See the [build completion guide](docs/BUILD_COMPLETION_GUIDE_2026-12-11.md) for the remaining product and device acceptance gates.

## 4 December 2026 implementation update

The Local Agent streaming decoder finds the top-level `message` field even when tool `actions` are serialized first, while keeping the parse buffer bounded. Tone-edit exports preserve transparency as PNG and use JPEG for opaque images. Regression tests cover property ordering, split chunks, output-format selection and cached-model checksum/size validation. Cached-model verification runs on IO and avoids repeated hashing when the file fingerprint is unchanged.

## 3 December 2026 implementation update

The first user-facing Generation Intelligence workflow is implemented. Supported metadata is limited to allowlisted ComfyUI/AUTOMATIC1111 fields in PNG tEXt/iTXt chunks; raw prompts are not stored. Character groups, manual lineage and user-selected reference links are available. The later bounded video keyframe index adds scene-context features to source videos, but does not infer fictional-character identity or continuity.

## Diagnostics

Aura records app-owned Timber log levels locally and offers a user-initiated full-log export. See [docs/DIAGNOSTICS.md](docs/DIAGNOSTICS.md) for retention, redaction and scope details.
