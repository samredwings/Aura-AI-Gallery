ocal LaMa path remains independent and cloud failures never silently fall back to local inference.
- [x] Declare the required Android dataSync foreground-service type for WorkManager model downloads; verify both LaMa and Qwen downloads on Android 15.
- [x] Refresh the Room-backed gallery index immediately after AI Erase publishes a derivative.
- [x] Use on-device OCR to suggest text/watermark regions for review.
- [x] Run Qwen3 with its documented non-thinking mode and sampling settings for responsive structured chat.
- [x] Route explicit Settings commands deterministically so the app performs navigation rather than relying on small-model tool selection.
- [x] Bound AI Erase bitmap decode size and clean temporary masks on success, failure and cancellation.
- [x] Save edited media as a separate derivative and persist operation/prompt/model/version metadata in Room.
- [x] Gate Qwen3 downloads and inference on at least 4,096 MiB device RAM, 256 MiB app heap and `arm64-v8a` / `x86_64` ABI support.
- [x] Gate LaMa downloads and inference on at least 3,072 MiB device RAM, 192 MiB app heap and `arm64-v8a` / `x86_64` ABI support.
- [x] Enforce compatibility in the model manager and again inside the WorkManager download worker; explain unsupported configurations in the UI.
- [x] Add unit tests for RAM boundaries, app-heap boundaries, missing RAM data and 32-bit-only devices.
- [ ] Evaluate AI Erase quality for objects, text and watermarks on a labelled real-photo set.
- [ ] Validate model download and inference across supported device/memory classes.
- [ ] Add accessibility and localization reviews.
- [ ] Complete dependency, security, privacy, memory, performance and install/update reviews.
- [ ] Implement general prompt-driven generative image editing only as a separately scoped feature; the existing agent and AI Erase are not a general image generator.

### Local model device-compatibility policy

The current runtime gate uses `ActivityManager.MemoryInfo.totalMem`, `ActivityManager.memoryClass` and `Build.SUPPORTED_ABIS`. Qwen3 0.6B requires at least 4,096 MiB reported device RAM and a 256 MiB app heap; LaMa requires 3,072 MiB and a 192 MiB app heap. Both models require `arm64-v8a` or `x86_64`. Unknown RAM and unsupported ABIs fail closed. These are conservative eligibility heuristics, not measured inference-performance guarantees; physical-device download, initialization, memory, thermal and latency validation remains open. See [model device compatibility](docs/MODEL_DEVICE_COMPATIBILITY.md).

## M6 — Generation Intelligence foundation (staged feature)

**Status: Initial local workflow implemented on 3 December; automatic generation recognition is not complete.** This stage is intentionally separate from personal-photo M2 face recognition.

- [x] Preserve existing MediaStore, Room, scene recognition, People and AI Set pipelines.
- [x] Add Room v12 generation provenance records with optional parent, provider/model/job, optional prompt/hash/seed and metadata-trust label.
- [x] Add typed `media_relationships` with evidence source, bounded raw score, algorithm version and review state.
- [x] Add user-managed fictional-character profiles and membership separate from personal `person_clusters`.
- [x] Add a versioned visual-feature storage slot separate from face identity embeddings.
- [x] Add pure domain validation and register an additive v11→v12 migration.
- [x] Parse allowlisted Automatic1111 `parameters` and ComfyUI `prompt` fields from bounded PNG tEXt/iTXt chunks; hash optional prompt text, discard raw prompt, and mark imports `UNVERIFIED`.
- [x] Provide explicit user confirmation for imported metadata and invalidate that trust when re-imported fields change.
- [x] Add a validated repository boundary for character CRUD/membership, typed relationship writes, symmetric endpoint normalization and suggestion review.
- [x] Capture user-confirmed parent/variation and continuation links between existing library media; record a confirmed parent link in provenance.
- [x] Build the initial Smart Collections entry and category views for People, Characters, Generation Sets, Similar Shots, Moments and Video Sequences. Existing People and AI Sets remain separate routes.
- [x] Run all 28 Android instrumentation tests on an API 35 emulator; smoke-test Explore/Albums navigation, character creation/persistence, Lineage controls and actual Automatic1111 PNG import through MediaStore.
- [ ] Capture `AURA_JOB` parent/job provenance directly from a first-party generation workflow; no such image-generation job pipeline exists in this app yet.
- [ ] Select and validate a dedicated character/subject feature model that tolerates face changes; do not use SFace as fictional-character identity.
- [ ] Build bounded video keyframe/scene-change indexing and parent-video frame relationships.
- [ ] Add labelled changed-face variations, unrelated look-alikes, outfits/styles, false-merge/false-split and user-correction evaluation.
- [ ] Complete privacy, licensing, cache/encryption, memory, battery and physical-device validation.

**M6 boundary:** supported PNG metadata import, user-managed fictional-character groups, manual lineage and a Smart Collections front door are implemented. API 35 instrumentation passes 28/28 and an actual tagged PNG was imported through the UI. Imported metadata remains untrusted until explicitly confirmed; similarity is not identity proof. Automatic fictional-character matching and video keyframe intelligence are not shipped. Physical-device validation remains open. See `docs/GENERATION_INTELLIGENCE.md`.

## Cross-milestone quality gates

- [ ] Add a focused regression test for every new behavior; start bug fixes with a failing reproduction when behavior is broken.
- [x] Use the committed Gradle wrapper and documented checks.
- [ ] Never claim fake IDs, mock media, simulated backup or untested success as working product behavior.
- [x] Keep Room migrations explicit; no destructive migration fallback.
- [ ] Never commit credentials, signing keys, private media or user tokens.
- [x] Keep README, this roadmap and docs/PROJECT_PLAN.md aligned with the 3 December implementation changes; recheck after each subsequent feature commit.
- [x] Retain obsolete account/build handoff records under `docs/archive/` as provenance, not active implementation instructions.
- [ ] Commit and push completed work to main and verify the remote commit.

## M1 — Performance benchmark record

The app emits local Timber events prefixed with PERF metric=. These are measurement points, not proof of acceptance. The following historical emulator measurements were taken with SwiftShader software rendering and must not be described as physical-hardware results.

| Measure | Target | Recorded result | Status |
|---|---:|---|---|
| Cold start to first visible gallery content | Under 2 s | Earlier: 2,025 ms (missed by 25 ms); later single observation: about 1,910 ms | Repeatability pending |
| MediaStore load for 1,001 images | Under 5 s | 1,063 ms for item-count delta 0→1,001; first query was 703 ms but returned 0 rows | Within target on that emulator run |
| Incremental refresh for 10 new items | Under 500 ms | Not isolated in the recorded run | Not measured |
| Scroll frame timing | At least 95% within 16 ms | Optimized: 54.4% janky frames / 46 ms median; baseline about 55% / 46 ms median | Failed on SwiftShader; not a hardware pass |
| Heap after initial gallery/scan | Under 128 MB | 14.1 MB used heap | Within target on that run |
| Peak heap during scroll | Under 256 MB | 9.56 MB peak used heap | Within target on that run |

Use the repeatable device script after warm-up and keep full logs:

    bash tools/benchmark-gallery-scroll.sh /path/to/app-debug.apk

The script checks the active grid count (1,000 minimum by default), sample presence and the 95% within-16-ms target. Run at least three warm physical-device passes and record manufacturer/model, Android version/API, build variant, item count, cold-start time, MediaStore refresh, frame count, within-16-ms percentage and peak heap. CI fixture tests validate the script; they do not measure a phone.

## Implementation and verification history

| Date | Update |
|---|---|
| 2026-11-19 | Established the Android build foundation, MediaStore/Photo Picker gallery, Compose design system and initial roadmap. |
| 2026-11-19 | Added scene feature extraction, video-frame sampling, AI Set persistence and user management. Initial runtime smoke tests were synthetic/emulator tests, not labelled accuracy evaluations. |
| 2026-11-20 | Hardened Room error handling, permission denial/settings routing and stale-cache visibility after permission revocation; API 35 emulator permission transitions passed. |
| 2026-11-27 | Added Android API 35 Room migration instrumentation and debug APK artifact publication. |
| 2026-11-29 | Added SFace face embeddings, saved People-group review actions, duplicate review hardening, local agent chat persistence, skill/action bounds and AI Erase/OCR selection refinements. |
| 2026-11-30 | Added API 35 tone bitmap instrumentation proving independent output bitmap and source-pixel preservation; full export/revert remains open. |
| 2026-12-01 | Reconciled repository docs to main, committed Room schema v11, added CI schema-drift guard and removed an unreferenced legacy OptimizeScreen composable. GitHub Actions run #259 passed all configured steps, including API 35 Room migration instrumentation, and uploaded aura-gallery-debug-apk-259. |
| 2026-12-02 | Hardened Local Agent inference with Qwen3 non-thinking turns and deterministic explicit Settings navigation. |
| 2026-12-02 | Hardened the Colab bridge health handshake, multipart request client, bounded image responses and explicit HTTP 422 handling; added focused client tests. The transport client is not yet wired into the editor workflow. |
| 2026-12-02 | Hardened Hilt model downloads with bounded retry handling, atomic installation and SHA-256 validation; added download-policy regression tests. |
| 2026-12-02 | Added per-model RAM/app-heap/64-bit-ABI eligibility gates to download and runtime paths, UI explanations and device-policy tests; reconciled model compatibility guidance. Current-HEAD CI remains pending verification. |
| 2026-12-02 | Added MediaStore export version-history instrumentation coverage; physical-device execution and full export/revert acceptance remain open. Archived five obsolete account/build handoff records under `docs/archive/`. |
| 2026-12-02 | Added additive Room v12 Generation Intelligence foundation: provenance, typed media relationships, fictional-character groups, versioned visual-feature storage, domain validation and migration tests. Automatic character/video recognition and Smart Collections UI remain future work. |
| 2026-12-03 | Wired the authenticated Colab `/v1/edit` transport into AI Erase as an explicit cloud engine, reused encrypted bridge credentials, added upload/geometry guards and persisted cloud output as a separate derivative plus Room version record. Local checks passed for benchmark fixtures, Kotlin integrity, debug/release unit tests, lint, debug/release APKs, generated version and Room v7/v12 drift guards. Live Colab and physical-device quality/performance validation remain open. |
| 2026-12-03 | Implemented the initial Generation Intelligence user workflow: bounded ComfyUI/Automatic1111 PNG metadata import with prompt hashing and explicit trust, a validated Room repository, user-managed fictional-character groups, manual confirmed lineage/relationships, review/filter screens and Smart Collections entry points from Albums and Explore. Focused parser/reader tests, Android instrumentation-test compilation and Kotlin compilation passed; full gates and emulator execution remain pending. Dedicated visual matching and video keyframe indexing remain future work. |

## Status vocabulary

- **Not started:** no implementation exists in active main.
- **In progress:** implementation exists but exit criteria are not met.
- **Blocked:** an identified external input, decision or platform constraint prevents progress.
- **Done with evidence:** implementation is committed and the relevant acceptance criteria are supported by reproducible evidence.
