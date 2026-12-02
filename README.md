# Aura AI Gallery — Android

Aura AI Gallery is a phone-first Android gallery for device photos and videos. The Android app is the product and the source of truth for the media catalogue. Media is read through MediaStore or selected with Android Photo Picker; recognition and editing workflows are designed to keep source media on the device.

- Application ID: ai.sakana.aura.gallery
- Repository: samredwings/Aura-AI-Gallery
- Active branch: main
- Minimum Android: API 26
- Compile SDK / target SDK: 36 / 36
- Build toolchain: Gradle 8.13, AGP 8.13.2, JDK 17, Kotlin 2.3.20, KSP 2.3.12

## Repository status — 2 December 2026

GitHub's live branch inventory was checked during this documentation refresh: main is the only live remote branch. Names such as android/rebuild-m1, android/account-1-m1-hardening and legacy-reference/ai-studio-web are historical references, not current branches. Start work from main and commit completed work directly to it.

The latest fully documented successful baseline remains [workflow run #279](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/46868988989), for commit `012a64f3e58baf9b5d30c07a9ebda915fde24855`. It passed compile/check, unit tests, lint, debug and minified release APK builds, generated-version validation, Room v7/v12 checks, schema-drift validation and API 35 Room migration instrumentation, and published `aura-gallery-debug-apk-279`. Later commits add Colab bridge transport, model-download hardening, RAM/heap/ABI gating, documentation updates and MediaStore version-history instrumentation. CI for current HEAD `2d2d155422a8253cea4bd59c2245d41072b983e3` is pending verification; the #279 result is not evidence for those later changes.

## What is implemented

- Real photo and video library backed by MediaStore, with Android Photo Picker import, albums, favourites, media viewing and recently deleted/recovery flows.
- Permission-aware media access, including Android 14+ partial photo/video selection and hiding cached media when all media permissions are revoked.
- On-device scene feature extraction for photos and sampled video frames; visual similarity clusters are presented as suggestions and can be reviewed into user-managed AI Sets.
- On-device face detection plus aligned SFace face embeddings. Candidate repeated-person groups are suggestions; users can save, rename, merge, split or remove saved People groups.
- Room v12 Generation Intelligence foundation for local generation provenance, typed asset relationships, user-managed fictional-character groups and versioned visual-feature storage. Automatic changed-face character recognition, generator metadata parsers, video continuity and the Smart Collections UI remain future work.
- Exact duplicate detection using SHA-256 and similar-photo candidate grouping using perceptual hashes, Hamming distance and locality-sensitive hashing. Review actions use recoverable Aura Trash.
- Non-destructive tone editing with Room-backed edit history and named presets. Edited photos are written as separate MediaStore derivatives; original media is not overwritten.
- Aura Local Agent with a local Qwen3 0.6B chat model, message-bubble chat UI, bounded structured actions, locally stored chat history and Markdown/text skill guidance. Model eligibility is gated by device RAM, app heap and 64-bit ABI before download or inference.
- Optional Google Colab GPU bridge setup in Aura Agent, with an authenticated HTTPS health handshake, encrypted local token storage, a user-owned SDXL inpainting notebook and a unit-tested Android multipart transport client. Wiring the editor's selected image and reviewed mask into that client remains open; the editor does not yet run Colab inpainting end to end.
- AI Erase with a separate local LaMa inpainting model, manual masks, on-device OCR-assisted text/watermark region selection and separate edited versions. The Editor's AI Tools hand off object/text removal to this flow; canvas extension still requires a separate generative image model. Both local models have explicit RAM, app-heap and ABI eligibility rules.
- Diagnostic and performance measurement hooks, an API 35 migration-test workflow, and a repeatable physical-device scroll benchmark script.

Initial media recognition samples at most three evenly spaced frames per eligible video, skips videos above 500 MB or ten minutes, and throttles persisted progress updates. Videos outside the initial-analysis limits are reported as skipped rather than retried as failures.

These capabilities do not mean that every acceptance gate is closed. Scene/person clustering accuracy, AI Erase quality on a labelled real-photo set, the full export/revert workflow, API 33/34/36 permission acceptance and representative physical-device performance remain open. Cloud backup is intentionally parked; cloud provider flags remain disabled and local gallery/recognition must not depend on accounts.

## Build and verify

Use JDK 17 and the checked-in Gradle wrapper from the repository root:

    ./gradlew --no-daemon :app:check :app:testDebugUnitTest :app:lint
    ./gradlew --no-daemon :app:assembleDebug
    ./gradlew --no-daemon :app:assembleRelease

The debug APK is written to app/build/outputs/apk/debug/app-debug.apk. The release build is minified; it is unsigned unless all four local release-signing environment values are configured as described in [Release signing](docs/RELEASE_SIGNING.md).

GitHub Actions runs the same compile/test/lint and APK builds, checks the generated Android version, verifies checked-in Room schemas v12 and v7, rejects schema drift, runs Room migration instrumentation on an API 35 emulator, and uploads the debug APK on pushes to main. The artifact name pattern is aura-gallery-debug-apk-<run-number> and retention is 14 days. Download it from the Actions run's Artifacts section; the APK is inside the downloaded ZIP.

The current Room database version is 12. The authoritative exports are app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/7.json and 12.json; v11 remains the migration source for the v12 additive Generation Intelligence tables. Do not replace the repository's v7 export with the separately uploaded placeholder schema file; the CI check validates the real tracked snapshot and the v12 schema generated from current source.

## Documentation

- [Project plan](docs/PROJECT_PLAN.md) — architecture, baseline, milestones and release gates.
- [Roadmap](ROADMAP.md) — implementation checklist, benchmark data and status.
- [Physical-device performance validation](docs/DEVICE_PERFORMANCE_VALIDATION.md) — repeatable ADB benchmark procedure and evidence requirements.
- [Local Agent and AI Erase](docs/LOCAL_AGENT.md) — model setup, supported actions, safety boundaries and workflows.
- [Model device compatibility](docs/MODEL_DEVICE_COMPATIBILITY.md) — RAM/heap/ABI gates and validation limits.
- [Google Colab GPU Bridge](docs/GOOGLE_COLAB_GPU_BRIDGE.md) — personal Colab setup, API contract, connection security and current integration scope.
- [Recognition models](docs/RECOGNITION_MODEL.md) — personal scene and face model provenance, preprocessing and validation limits.
- [Generation Intelligence](docs/GENERATION_INTELLIGENCE.md) — generated-media provenance, fictional-character relationships, video continuity design and implementation status.
- [Release signing](docs/RELEASE_SIGNING.md) — local signing configuration and the current unsigned CI behavior.
- [Historical build review](docs/archive/BUILD_REVIEW_2026-11-19.md) — the 19 November snapshot only.
- [Archived handoff and build records](docs/archive/) — historical provenance only, not current ownership maps or implementation checklists.

Model binaries are downloaded or generated during the build/runtime flow and verified against pinned SHA-256 values where configured; they are not committed as large binaries. The bundled font and model license notices remain under app/src/main/assets.
