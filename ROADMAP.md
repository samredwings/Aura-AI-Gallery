# Aura AI Gallery — Implementation Roadmap

**Last reconciled:** 1 December 2026
**Active source:** GitHub main
**Product priority:** private, on-device gallery and recognition first; cloud backup remains optional and parked.

This roadmap describes the current Android source, not the historic account branches or web prototype. A checked box means the code or test exists; it does not automatically mean the milestone's real-device or product-quality exit gate has passed.

## Current repository and CI status

- GitHub's live branch inventory was checked on 1 December 2026: main is the only live remote branch. Earlier branch names in handoff records are historical.
- Room database version is 11. The checked-in v7 schema is the migration baseline; v11 is the current generated schema.
- Latest verified CI result: [Android workflow run #259](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/46505240376), for commit `3b9f9e952dbf705c0e6f41795ccdd3336654406f` on `main`. It passed all configured steps: compile/check, unit tests, lint, debug and minified release builds, generated-version check, Room v11/v7 checks, schema-drift guard and API 35 Room migration instrumentation. It published `aura-gallery-debug-apk-259` (152,005,721 bytes; expires 14 December 2026 at 20:30 UTC).
- CI is JDK 17. It validates benchmark script syntax and fixture tests, and uploads the debug APK artifact on pushes to main with 14-day retention. It does not prove physical-device performance.

## M0 — Android build foundation

**Status: Done with evidence for the current Android build pipeline.**

- [x] Keep a checked-in Gradle 8.13 wrapper.
- [x] Build the Android application with AGP 8.13.2, Kotlin 2.3.20 and JDK 17.
- [x] Use one :app module, Hilt, Jetpack Compose and Room.
- [x] Keep the application ID ai.sakana.aura.gallery and SDK floor at API 26.
- [x] Add GitHub Actions build, lint, unit-test, debug APK and minified release APK jobs.
- [x] Upload a debug APK artifact from main pushes.
- [x] Generate the Android version code/name from the GitHub Actions run number with a local development fallback.
- [x] Commit the authentic Room v7 baseline and generated Room v11 schema.
- [x] Make CI fail when schema generation changes a tracked snapshot or produces an uncommitted schema.

The release APK built by CI is minified but unsigned. The workflow does not currently publish a signed release artifact.

## M1 — Real gallery and media access

**Status: Implementation in place; device acceptance remains open.**

- [x] Load real photo and video content through MediaStore.
- [x] Support Android Photo Picker image/video selection without requiring broad library permissions for picked media.
- [x] Handle version-specific media permissions, including Android 14+ partial visual-media selection.
- [x] Hide cached media metadata and reset media-dependent screens when all media grants are revoked.
- [x] Add Library, Albums, favourites, media viewer and Recently Deleted/recovery flows.
- [x] Add stable keys for virtual albums and regression coverage for duplicate album-key crashes.
- [x] Keep Room read/write failures in a safe UI error state; avoid crashing media-observation collectors on SQLite exceptions.
- [x] Add denial/settings routing, permission re-grant refresh and recovery handling.
- [x] Add local performance instrumentation and a repeatable ADB scroll benchmark runner.
- [x] Test API 35 permission transitions on the emulator.
- [x] Test the benchmark analyzer against one passing fixture and four failure fixtures in CI.
- [ ] Verify media permission acceptance on API 33, 34 and 36.
- [ ] Run three or more warm physical-device performance passes on representative Android hardware and meet the 95% within-16-ms frame target.

**M1 exit criteria:** real media remains visible under permitted access, 1,000+ items scroll without stutter/OOM, favourites survive restart, API 33/34/36 permission flows pass, and physical hardware meets the frame target. The emulator-only measurements below do not close these gates.

## M2 — On-device recognition, AI Sets and People

**Status: Core pipeline and user review actions are implemented; recognition-quality acceptance remains open.**

### Scene and video analysis

- [x] Download the pinned MediaPipe MobileNet V3 Small float32 model and verify its SHA-256 before packaging.
- [x] Generate normalized scene feature vectors locally for photos.
- [x] Sample at most three evenly spaced video frames, enforce initial-analysis limits of 500 MB / 10 minutes, and aggregate frame features.
- [x] Skip oversized or overlong videos without retrying them as analysis failures; throttle persisted progress updates to every five items plus the final update.
- [x] Persist scene embeddings and source fingerprints in Room.
- [x] Generate visual-similarity candidate clusters with a deterministic clustering implementation.
- [x] Keep scene similarity separate from face identity and exact duplicate identity.
- [x] Support saving and managing user-confirmed AI Sets and their memberships.
- [ ] Measure scene-cluster precision/recall on a labelled library with recurring setups, different dates and visually similar but unrelated locations.
- [ ] Verify analysis latency, thermal behavior and memory use on representative physical devices.

### Face detection and repeated-person suggestions

- [x] Detect faces locally with ML Kit and persist face boxes/landmarks.
- [x] Download the pinned OpenCV Zoo SFace quantized ONNX model and verify its SHA-256.
- [x] Align eligible faces from five landmarks to the SFace 112×112 input.
- [x] Generate and L2-normalize face embeddings locally with ONNX Runtime.
- [x] Persist face embeddings separately from scene embeddings.
- [x] Generate conservative repeated-person candidates; do not combine two observations from the same media item in one suggested cluster.
- [x] Provide review actions for saving a suggestion, renaming, merging, splitting or removing saved People groups.
- [ ] Calibrate the repeated-person threshold against a labelled, diverse photo set and report false-merge/false-split results.
- [ ] Validate face analysis on real devices, including memory and battery/thermal behavior.
- [ ] Confirm model redistribution and training-data provenance before commercial model-weight distribution.

**M2 exit criteria:** both scene and person suggestions have labelled precision/recall evidence, user corrections remain reversible and understandable, and all media analysis is local. An embedding or a suggested cluster is not a verified identity.

## M3 — Duplicate review, non-destructive editing and export

**Status: Core feature implementation is present; complete MediaStore export/revert acceptance remains open.**

### Duplicate detection

- [x] Hash file bytes with SHA-256 for exact duplicate identity.
- [x] Generate 64-bit perceptual dHash features for similar-photo candidates.
- [x] Generate candidate pairs using disjoint-band locality-sensitive hashing and verify candidates with Hamming distance.
- [x] Keep exact duplicates distinct from recompressed/resized/visually similar candidates.
- [x] Add exact/similar scan use cases, review UI and focused tests.
- [x] Route the active Optimize destination to DuplicateReviewScreen; the unused legacy OptimizeScreen composable was removed.
- [x] Move copies through recoverable Aura Trash only after explicit user review.
- [x] Await Trash batch operations and invalidate stale groups after partial failures.
- [ ] Test large-library duplicate scan time and memory on representative devices.

### Tone editing and export

- [x] Persist brightness, contrast, saturation and warmth in Room edit history.
- [x] Support named presets and active edit-history actions.
- [x] Use a shared ColorMatrix rendering path for preview and exported derivatives.
- [x] Support rotation/crop options, JPEG quality and destination folder settings.
- [x] Write output via MediaStore with IS_PENDING until the export is complete; delete incomplete output on failure.
- [x] Add progress reporting and move bitmap work off the main thread.
- [x] Preserve source pixels for identity edits in Android bitmap-level tests and prove saturation edits only change the derivative.
- [ ] Add full end-to-end export/revert instrumentation proving original bytes/pixels remain unchanged and the derivative is visible in the system gallery.
- [ ] Verify EXIF, orientation and optional edit metadata behavior on a varied image corpus.

**M3 exit criteria:** exact same-byte files are detected, recompressed copies are similar rather than exact, exports appear in the system gallery, and revert never overwrites or degrades the original.

## M4 — Optional cloud import, export and backup

**Status: Parked / not started. It must not delay local gallery or recognition.**

- [ ] Choose a provider-neutral backup contract and data-retention model.
- [ ] Implement real OAuth and provider-backed transfer for the selected provider.
- [ ] Implement Dropbox only if prioritized as an explicit provider; do not infer provider support from a dependency or UI placeholder.
- [ ] Store credentials in an appropriate secure store and keep tokens out of logs, source and ordinary preferences.
- [ ] Add unique WorkManager jobs, constraints, retry/backoff and cancellation.
- [ ] Make uploads resumable and idempotent across process death.
- [ ] Persist item-level remote state and recover from auth expiry, quota and provider failures.
- [ ] Test using real provider accounts and byte-for-byte downloaded-file comparison.

**M4 exit criteria:** a killed sync resumes without duplicate uploads, offline work queues and drains under its configured constraints, provider failures are recoverable, and no simulated delay loop is presented as backup.

## M5 — Local Agent, AI Erase and product hardening

**Status: Local-agent and AI Erase vertical slices are implemented; quality and production acceptance remain open.**

- [x] Add Qwen3 0.6B local cha