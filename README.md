# Aura AI Gallery — Android

Aura AI Gallery is a phone-first Android gallery for device photos and videos. The Android app is the product and the source of truth for the media catalogue. Media is read through MediaStore or selected with Android Photo Picker; recognition and editing workflows are designed to keep source media on the device.

- Application ID: ai.sakana.aura.gallery
- Repository: samredwings/Aura-AI-Gallery
- Active branch: main
- Minimum Android: API 26
- Compile SDK / target SDK: 36 / 36
- Build toolchain: Gradle 8.13, AGP 8.13.2, JDK 21 CI, Java 17 bytecode, Kotlin 2.3.20, KSP 2.3.12

## Repository status — 29 December 2026

Audited Android source checkpoint: merge commit [`58917fe3d085005f645bc97b9db978df3327fcc5`](https://github.com/samredwings/Aura-AI-Gallery/commit/58917fe3d085005f645bc97b9db978df3327fcc5), PR [#31](https://github.com/samredwings/Aura-AI-Gallery/pull/31). The documentation-only re-audit updates that follow are committed on `main`; no Android application source changed after this audited code checkpoint. Exact-SHA Android verification [run #1000](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52233484215) and supply-chain [run #1000](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52233484345) both completed successfully on this checkpoint. The Android `verify` job and API 33, 34 and 36 instrumentation jobs passed; API 35 instrumentation and its host-driven media-permission scenarios passed inside the main verification job. Each API instrumentation report recorded 93 tests, 0 failures, 0 errors and 1 skipped. The host controller validated six permission states on API 33 and seven on API 34–36.

The same-SHA supply-chain run generated the resolved CycloneDX SBOM, license map and OSV evidence; its artifact is `aura-supply-chain-evidence-287`. The normalized aggregate scan contains five HIGH package/version records across two advisories and no CRITICAL records. These are resolved-configuration findings, not proof that every affected dependency ships in the APK or is runtime reachable; dependency-path and release-runtime triage remain open.

Universal and ARM64 debug APK artifacts were uploaded. The minified release APK and AAB passed build/packaging and R8/ONNX checks, but the workflow reported missing release-signing secrets (`AURA_RELEASE_KEYSTORE_BASE64`, `AURA_RELEASE_STORE_PASSWORD`, `AURA_RELEASE_KEY_ALIAS`, `AURA_RELEASE_KEY_PASSWORD`). Debug artifacts therefore use the temporary runner key; the minified release outputs are not a signed production release. See [Release signing](docs/RELEASE_SIGNING.md).

Physical-device performance/memory/thermal trials, interactive permission UX, local Agent inference and recovery, real-photo recognition/edit quality, live Hugging Face CLIPSeg provider behavior, Colab workflows, ONNX network capture, accessibility, second-device backup/restore and signed APK/AAB publication remain separate acceptance gates. CLIPSeg is an optional remote mask proposer, not an offline segmentation model. The previous API 35 emulator scroll benchmark remains a historical emulator result, not physical-device evidence. See the [device acceptance plan](docs/DEVICE_ACCEPTANCE_PLAN.md), [device performance record](docs/DEVICE_PERFORMANCE_VALIDATION.md), [project plan](docs/PROJECT_PLAN.md) and [deep re-audit](docs/audits/RE_AUDIT_2026-12-29.md).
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
- Optional Google Colab GPU bridge setup in Aura Agent, with an authenticated HTTPS health handshake, encrypted local token storage, a user-owned SDXL inpainting notebook and a bounded multipart Android client. AI Erase offers an explicit **On-device** or **Colab GPU** engine choice. Cloud execution sends only the selected image and reviewed mask after the user starts the action; each upload is capped at 15 MiB, the server processes a padded crop around the reviewed mask, returns a lossless PNG up to 40 MiB, and rejects larger results rather than re-encoding untouched pixels. Remote failures do not silently fall back to local inference.
- AI Erase with a separate local LaMa inpainting model, manual masks, on-device OCR-assisted text/watermark region selection and separate edited versions. Both local and Colab results are saved as new MediaStore derivatives with Room version metadata; the source image is never overwritten. Canvas extension still requires a separate generative image model. Local model eligibility has explicit RAM, app-heap and ABI rules.
- Video Studio with text removal/replacement, frame-wise mask tracking and inpainting, lighting correction, restore, enhance, 2× upscale, 0.5×–2× speed ramp, full-video soundtrack replacement, and picture-in-picture overlay. PiP supports four corners and 15%–45% size; overlay audio is ignored and base audio is preserved. Base video, replacement audio and overlay limits are 120 MiB, 30 MiB and 60 MiB respectively; the bridge request cap is 192 MiB. Optical-flow tracking can drift at scene cuts/occlusion, frame-wise inpainting can flicker, and lighting uses OpenCV correction rather than learned relighting. Real Colab GPU quality acceptance remains open.
- Password-encrypted local Room database export/restore from Settings. This saves Aura metadata and state, not original photos/videos. Cloud backup/provider sync remains intentionally parked.
- Diagnostic and performance measurement hooks for Java heap, native heap and PSS, an API 35 migration-test workflow, and a repeatable device scroll benchmark script. Physical-device benchmark acceptance remains open.

Initial scene recognition samples at most three evenly spaced frames per eligible video, skips videos above 500 MB or ten minutes, and throttles persisted progress updates. A separate resumable keyframe feature index processes batches of up to 100 video URIs and persists its last completed URI. Videos outside initial-analysis limits are reported as skipped rather than retried as failures.

These capabilities do not mean that every acceptance gate is closed. Scene/person clustering accuracy, AI Erase and video-edit quality on labelled real samples, Colab GPU integration, the full export/revert workflow, API 33/34/36 interactive permission acceptance and representative physical-device performance remain open. The December 13 emulator scroll run failed its 95% frame-time gate and is not treated as physical-device evidence. Cloud backup is intentionally parked; local encrypted database backup is available, cloud provider flags remain disabled, and local gallery/recognition must not depend on accounts.

## Android AI runtime direction

Aura's Android-first runtime decisions are documented in [Android AI Runtime Architecture](docs/ANDROID_AI_RUNTIME_ARCHITECTURE.md). LiteRT-LM remains the local chat runtime; LiteRT CompiledModel is a candidate for supported on-device vision models; NCNN is already packaged but still needs a real model-session feature; ONNX/LaMa remains the current local inpainting path. LiteLLM is an optional server-side gateway for supported cloud APIs, not an Android editing runtime. Image/video operations are capability- and provider-specific, and remote processing requires explicit consent.

## Build and verify

Use JDK 21 (the configured CI toolchain) and the checked-in Gradle wrapper from the repository root:

    ./gradlew --no-daemon :app:check :app:testDebugUnitTest :app:lint
    ./gradlew --no-daemon :app:assembleDebug
    ./gradlew --no-daemon :app:assembleRelease

The default debug APK is written to app/build/outputs/apk/debug/app-debug.apk and includes arm64-v8a, armeabi-v7a, and x86_64 native libraries. To build only for an arm64 phone, run `./gradlew --no-daemon -PauraAbiFilters=arm64-v8a :app:assembleDebug`. The release build is minified; it is unsigned unless all four local release-signing environment values are configured as described in [Release signing](docs/RELEASE_SIGNING.md).

GitHub Actions runs compile/test/lint, visual baselines, universal and ARM64 APK builds, minified release APK/AAB checks, generated-version validation, Room schema checks for v7, v15, v18, v19, v20 and current v21, schema-drift rejection, the API 35 Room migration and host-driven media-permission sequence, and a serialized API 33/34/36 instrumentation matrix. The host controller applies and verifies the supported permission states on each API level; this is emulator-driven state validation, not proof of the interactive Android consent-dialog journey. A separate supply-chain workflow performs strict dependency verification, CycloneDX SBOM generation, license extraction and OSV scanning. Interactive permission acceptance (prompt, partial picker, denial/settings routing, revoke and re-grant) and physical-device performance remain manual acceptance gates. CI preserves and uploads the universal debug APK (`aura-gallery-universal-debug-apk-<run-number>`) before rebuilding the smaller ARM64-only package. It then checks the ARM64 package's ZIP integrity, APK signature, ZIP alignment, and ABI contents and uploads it as `aura-gallery-arm64-debug-apk-<run-number>`. Both artifacts are retained for 14 days on pull-request runs and pushes to main. Download the universal artifact for arm64-v8a, armeabi-v7a, or x86_64 devices; download the ARM64-only artifact for arm64-v8a phones when the smaller package is preferred. Each Actions artifact is a ZIP containing the named APK.

The current Room database version is **21**. The authoritative schema exports are under `app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/`; the current export is `21.json`, and the authentic v7 migration baseline plus intermediate versioned schemas are retained for migration testing. CI explicitly verifies schemas v7, v15, v18, v19, v20 and v21 and fails if schema generation changes a tracked snapshot. The historical migration milestones include v14→v15 Agent attachment references, v15→v16 local Agent memories, v16→v17 removal of the unused edit-job table, and v17→v18 separation of Aura-only recovery from Android MediaStore trash. Consult the checked-in Room migrations, schemas and instrumentation tests for the complete v18→v21 sequence. The Local Agent stores unapproved tool proposals locally, restores them after process restart, and never dispatches them until the user explicitly approves the review card. Approval atomically consumes the queue before execution so a restored or repeated callback cannot replay it automatically.

## Documentation

- [Android device permissions](docs/ANDROID_DEVICE_PERMISSIONS.md) — runtime prompts, install-time declarations and permissions intentionally not requested.
- [Build completion guide](docs/BUILD_COMPLETION_GUIDE_2026-12-11.md) — latest-source audit, successful CI evidence, remaining product gaps and release checklist.
- [Premium upgrade execution plan](docs/PREMIUM_UPGRADE_ROADMAP_2026-12-12.md) — premium S0–S4 sequence, source-audit reconciliation, validation evidence and remaining acceptance gates.
- [Roadmap](ROADMAP.md) — canonical implementation checklist, benchmark data and status.
- [AURA-11/AURA-12 integration status](docs/AURA-11-12_INTEGRATION_STATUS.md) — exact-SHA merge/CI evidence and open acceptance gates.
- [Device acceptance plan](docs/DEVICE_ACCEPTANCE_PLAN.md) — physical-device and product acceptance protocol.
- [Supply-chain hardening](docs/SUPPLY_CHAIN_HARDENING.md) — dependency verification, SBOM, license and vulnerability evidence.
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
