# Aura AI Gallery — Roadmap

**Baseline:** 19 November 2026  
**Plan:** [docs/PROJECT_PLAN.md](docs/PROJECT_PLAN.md)  
**Authoritative product/build spec:** Aura AI Gallery Spec v2.1 — Audit Reconciliation

## Current repository and CI state — 1 December 2026

- GitHub reports `main` at `a2ae5317209e2804e72a48ae33df58255ec41da6` as the only live remote branch. `android/rebuild-m1` and `legacy-reference/ai-studio-web` are historical names, not currently available refs.
- The latest verified Android workflow is [run #255](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/46466096625) on `main`; compile/lint/unit tests, debug and minified release APK builds, Room v11/v7 checks, API 35 Room migration instrumentation and artifact upload passed.
- Artifact: `aura-gallery-debug-apk-255` (152,009,849 bytes; expires 14 December 2026). CI success does not close physical-device, API 33/34/36, recognition-quality or full MediaStore export/revert acceptance.

## Status at baseline (historical — 19 November 2026)

- [x] Treat the previous AI Studio/web repository as a historical read-only reference; the formerly named `legacy-reference/ai-studio-web` remote branch is not live as of 1 December 2026.
- [x] Commit the approved implementation plan to `main`.
- [x] Recreate the clean Android foundation in the earlier Android rebuild branch; added a launcher Activity and Compose gallery entry point. That historical branch is no longer live; current development is on `main`.
- [x] Complete M0 and make the Android `main` branch build from a fresh checkout.

**Evidence note:** The isolated ParallelSandbox build on 18 November 2026 is historical only. M0 completion is based on the committed Android source and successful GitHub Actions run #247; physical-device installation remains a separate open acceptance item.

## Priority correction — primary intelligence feature

**Product rule:** Aura's primary purpose is to recognize related media and group it into People and AI Sets. Multi-cloud import/export/sync is optional and must not block local recognition or gallery use.

## M2 — On-device recognition and AI Sets

**Status: In progress — on-device scene suggestions, face-location detection and persistent user-confirmed AI Sets are implemented; model validation and person identity grouping remain incomplete.**

- [x] Bundle a pinned MediaPipe Image Embedder MobileNet V3 Small float32 model at build time; verify the downloaded model SHA-256 before packaging.
- [x] Run scene feature extraction entirely on-device; no image, video, embedding or face data is uploaded.
- [x] Sample video frames at 18%, 50% and 82% of duration and aggregate their normalized scene feature vectors.
- [x] Correct photo EXIF orientation before analysis and bound decoded image/frame dimensions.
- [x] Detect face locations on-device with bundled ML Kit Face Detection; persist normalized boxes and video frame timestamps separately from scene vectors.
- [x] Persist scene vectors, model version and source fingerprint in Room; add explicit v2→v3→v4 migrations.
- [x] Reuse cached embeddings only when both model version and source fingerprint match; include MediaStore modified time in the fingerprint.
- [x] Cluster compatible vectors with cosine similarity, LSH candidate search and deterministic union-find grouping; regression test a 300-item candidate bucket.
- [x] Connect People and AI Sets screens to real scan results and show honest progress/failure states.
- [x] Save a reviewed scene suggestion as a persistent, user-named AI Set.
- [x] Persist AI Set memberships independently of scene embeddings; add Room v4→v5 migration.
- [x] Support manual AI Set rename, merge, delete and removal of individual members (split/correction).
- [ ] Evaluate scene-similarity precision/recall against a labelled on-device set of recurring rooms, outfits, backgrounds and compositions; tune the threshold before treating suggestions as final AI Sets.
- [x] Add user-confirmed AI Sets with persistent names and manual merge, split, rename and membership editing.
- [x] Bundle the OpenCV Zoo SFace 2021 Dec INT8 model-directory Apache-2.0 license and attribution notice in `app/src/main/assets/model-licenses/`; expose the full license in Settings.
- [x] Implement per-face embeddings, normalization, similarity clustering and manually editable person identities with the bundled SFace model; keep the model revision explicit in persisted metadata.
- [ ] Complete independent review of SFace training-data provenance and any model-weight restrictions beyond the upstream model-directory Apache-2.0 license.
- [ ] Evaluate face-identity precision/recall and manual correction behaviour against a labelled, consented on-device dataset before claiming production-grade recognition.
- [ ] Add couple/person-combination grouping while keeping identities independent from scene groups.
- [ ] Validate recognition on a real 2,000+ item photo/video library, including cross-date and cross-video matches, memory use and scan interruption/retry.

**M2 exit criteria:** AI Set suggestions reliably group recurring visual setups across different dates while keeping person identity independent. People groups are based on a licensed and validated face embedding model—not face boxes or detector tracking IDs. Users can review and manually correct groups. All pixel processing and inference remains on-device.

## M0 — Android build foundation

**Status: Done with evidence — latest verified GitHub Actions run [#255](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/46466096625) passed compile, lint, unit tests, debug and minified release APK builds, Room schema v11/v7 checks and API 35 emulator migration/instrumentation tests. The `aura-gallery-debug-apk-255` artifact was published (152,009,849 bytes; expires 14 December 2026). Representative physical-device installation remains a separate open acceptance item.**

- [x] Create the clean Android implementation on the historical `android/rebuild-m1` branch; the former branch and the previously named legacy reference branch are not live remote refs now. Current work continues on `main`.
- [x] Set root project name to `AuraGallery` and application ID/namespace to `ai.sakana.aura.gallery`.
- [x] Add the complete Gradle 8.13 wrapper and pin AGP 8.13.2 / JDK 17 target / compileSdk 36 / targetSdk 36 / minSdk 26.
- [x] Pin Kotlin 2.3.20 with KSP 2.3.12; the complete JDK 17 toolchain combination passed the Android verification workflow.
- [x] Add a stable dependency version catalog; use stable releases only. Coil is pinned to 3.0.4 pending dependency compatibility review.
- [x] Add the single `:app` module, `@HiltAndroidApp` Application, and working Hilt/KSP wiring. Room 2.8.5 schema processing uses KSP; `kotlin-metadata-jvm:2.4.21` is added to the KSP processor path for LiteRT-LM metadata compatibility.
- [x] Add all referenced manifest resources: theme, backup rules, data-extraction rules, adaptive launcher icons and ProGuard rules.
- [x] Configure Timber and baseline unit/instrumentation test dependencies.
- [x] Add GitHub Actions workflow for wrapper validation, benchmark-analyzer fixture tests, `:app:check`, `:app:testDebugUnitTest`, `:app:lint`, debug and minified release APK builds, Room v11/v7 schema verification and API 35 emulator migration tests.
- [x] Add a required debug APK existence check and GitHub Actions artifact upload with 14-day retention; the latest verified artifact is `aura-gallery-debug-apk-255` from [run #255](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/46466096625), expiring 14 December 2026.
- [x] Build the Android checkout with the committed Gradle wrapper; the JDK 17 GitHub Actions workflow passed on the reviewed `main` commit.
- [x] Verify GitHub Actions run #255 publishes the debug APK artifact and passes the complete configured verification workflow.
- [ ] Install the #255 APK artifact on a representative physical Android device and verify first launch and install/update behavior.

**M0 exit criteria:** GitHub Actions completes successfully from a fresh checkout and publishes an installable debug APK artifact. No missing resource, manifest, wrapper or dependency-injection errors.

## M1 — Real gallery on the phone

**Status: In progress — the real-gallery vertical slice and a 1,001-item API 35 emulator exercise are implemented. The latest emulator used SwiftShader software rendering, so its scroll result is diagnostic only; representative hardware and API 33/34/36 acceptance remain pending.**

- [x] Implement MediaStore discovery for real device images; do not use drawable/sample media as gallery content.
- [x] Store real `content://` URIs and stable MediaStore IDs.
- [x] Add Room entities, DAO and database with one-shot reads, observation Flows and M1 URI/date/favourite indices. Hash/tag indices arrive with their later feature data.
- [x] Export Room schemas through KSP and keep destructive migration fallback disabled; add explicit migrations with each schema change.
- [x] Add instrumented MigrationTestHelper coverage for v1→v11, v6→v7, v6→v10, v7→v8, v8→v10, v9→v10 and v10→v11 upgrade paths, including media-row preservation and schema validation.
- [x] Execute the API 35 emulator-backed Room migration suite in CI; the historical upgrade paths and local-agent schema v11 migration passed in latest verified run #255.
- [x] Restore the repository's authentic Room v7 schema export (`app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/7.json`) in commit `c24a961`; it has a generated 32-character identity hash and is guarded against placeholder identity values in CI.
- [x] Add a focused `MigrationTestHelper` test for v7→v8 that validates the exported v8 schema, preserves a media row and checks the new hash/face/video columns and person/edit tables.
- [x] Execute the focused v7→v8 migration test in the API 35 CI run; media-row preservation and historical schema validation passed in latest verified run #255.
- [x] Use persisted epoch-millisecond `Long` timestamps.
- [x] Add repository interface/implementation and `ObserveMediaUseCase`; feature/UI code depends on domain models/contracts.
- [x] Build a Compose gallery grid with Coil 3 and a configured `SingletonImageLoader`.
- [x] Add Photo Picker import using `PickMultipleVisualMedia` as the no-permission path.
- [x] Add full-library permission handling for API 33 and API 34+, including `READ_MEDIA_VISUAL_USER_SELECTED` and partial-access UI.
- [x] Handle permission denial, revoked access and empty libraries without crashing; cached rows are hidden after all media grants are revoked. Invalid/revoked URI coverage remains pending.
- [x] Add favourite toggle and persist its state in Room.
- [x] Add loading, empty, permission-required, partial-access and recoverable-error UI states.
- [x] Apply the supplied five-screen UI design system: graphite/safelight palette, bundled licensed typefaces, square contact-sheet grid, hairline controls, localized metadata and the Library / People / Edit / Optimize / Settings destinations.
- [x] Add focused tests for persistence-to-domain media mapping, MediaStore refresh state preservation/hash invalidation, favourite toggling, and Trash/restore visibility in Room.
- [x] Exercise Android 15 / API 35 on a Pixel 9 emulator: limited photo selection, full photo/video grants, denial, repeated denial to app settings, full revocation and re-grant.
- [ ] Verify on API 33, 34 and 36, including API 34 multi-select/revoke and API 36 background revocation.
- [x] Run a 1,001-item scrolling/memory benchmark on the API 35 emulator; the latest release result is recorded below and is labelled emulator-only.
- [ ] Run the repeatable swipe benchmark on representative physical hardware and meet the 95% within-16-ms target.

**M1 exit criteria:**
- Real device photos display; no placeholder/drawable-backed gallery records.
- 1,000+ items scroll without stutter or OOM.
- Favourites survive force-stop and relaunch.
- API 33, 34 and 36 permission paths work; partial-access users still see selected media.
- Photo Picker imports continue working without broad library permission.

## M3 — Real deduplication, editing and export

**Status: In progress — exact/similar duplicate scanning and review are integrated; the editor has Room-backed edit history, saved export preferences and background export progress. Tone rendering now has Android pixel-level tests proving edits create a separate derivative and preserve source pixels; full MediaStore export/revert and varied-image acceptance remain open.**

- [x] Implement SHA-256 over file bytes for exact-duplicate identity.
- [x] Implement 64-bit dHash over decoded image content.
- [x] Implement disjoint-band LSH candidate generation with `threshold + 1` bands, exact Hamming-distance thresholding and transitive union-find clustering. Every pair within the threshold shares at least one complete band.
- [x] Keep exact duplicates separate from visually similar/near-duplicate groups.
- [x] Add hash indices and tests for exact matches, resized copies, recompression noise, brightness shifts and unrelated images.
- [x] Add duplicate review UI; destructive actions remain explicit and reversible through Aura Trash.
- [x] Persist non-destructive edit values in Room: brightness, contrast, saturation and warmth.
- [x] Persist named edit presets and active edit history; connect save, apply, branch, delete and reset actions to the editor.
- [x] Implement the ColorMatrix pipeline in the specified order: saturation → contrast → warmth, with brightness as translation.
- [x] Use the same ColorMatrix for live preview and the exported copy.
- [x] Wire saved export quality/location/edit-metadata preferences and the progress sheet to the editor's actual save operation; run bitmap I/O off the main thread.
- [x] Export edited images to the configured MediaStore folder (the current default is `Pictures/Aura Edits`) using `IS_PENDING` while writing.
- [x] Add Android bitmap-level tests proving the tone renderer creates an independent derivative, preserves source pixels under identity edits, and changes only the derivative for saturation edits.
- [ ] Complete end-to-end MediaStore export/revert tests proving original bytes/pixels remain unchanged, exported derivatives appear in the system gallery, and revert restores the original pixels.

**M3 exit criteria:**
- Two renamed copies of the same bytes are flagged as exact duplicates.
- A recompressed 80%-quality copy is identified as similar, not exact.
- Edited output is visible in the system gallery app.
- Revert/export does not overwrite the original; reverting restores original pixels.

## M4 — Optional cloud import, export and backup

**Status: Optional / not started — this must not delay local recognition.**

- [ ] Define provider-neutral cloud repository interface and item-level backup states.
- [ ] Implement real OAuth and upload for Google Drive API v3.
- [ ] Implement real Dropbox provider integration.
- [ ] Store credentials securely; never place access/refresh tokens in preferences, logs or source.
- [ ] Implement Hilt WorkManager integration and remove the default WorkManager initializer where required.
- [ ] Implement constraints (network/Wi-Fi and charging policy), retry/backoff and unique work.
- [ ] Make uploads resumable/idempotent so app restarts do not create duplicates.
- [ ] Persist per-item state and last successful remote identifier in Room.
- [ ] Add failure, cancellation, quota and authentication-expiry recovery states.
- [ ] Test with real provider accounts and byte-for-byte comparison of uploaded files.

**M3 exit criteria:**
- Killing the app mid-sync and reopening resumes without re-uploading completed items.
- Airplane mode queues work; eligible work drains when the required network is available.
- A file downloaded from Drive is byte-for-byte identical to the phone source.
- Provider errors are visible and recoverable; no simulated delay-loop is presented as backup.

## M5 — Advanced features and production hardening

**Status: In progress — local agent and AI Erase vertical slice implemented; broader production hardening and end-to-end image acceptance remain open.**

- [ ] Add Room FTS4 search across title, manual person labels, attire, environment and lighting.
- [ ] Add storage optimizer insights for large files, similar photos, screenshots and blurred photos.
- [ ] Add safe bulk actions with undo.
- [ ] Extract stable code into modules only when an actual seam and measurable benefit exist.
- [ ] Expand unit, integration, UI and screenshot tests.
- [x] Enable and validate R8/minification and release configuration; CI builds and verifies a non-empty minified release APK.
- [x] Add the on-device Aura Agent using LiteRT-LM/Qwen3 0.6B with structured JSON responses, an explicit action allowlist and bounded arguments.
- [x] Add local skill import from Markdown/text; imported instructions are guidance only and downloaded code is never executed.
- [x] Bound skill-file reads at the UI boundary to 20,000 characters; reject oversized imports before they reach the Room-backed skill parser.
- [x] Validate tool-result JSON against per-tool schemas, enforce field and payload limits, reject unknown tool names, and present media names/folder labels to the model as untrusted data.
- [x] Keep model-facing continuation-shot results within the shared six-group/six-sample limits while retaining complete local groups for user-confirmed save actions.
- [x] Propagate coroutine cancellation from gallery tool execution instead of converting cancellation into a recoverable tool-result error.
- [x] Rebuild the local LiteRT conversation and retry one time for recoverable model/conversation-state failures; ignore overlapping chat requests.
- [x] Add local-agent quick actions for library analysis, duplicate scanning and Settings.
- [x] Add focused regression tests for tool-result validation, payload limits, skill import bounds, native conversation recovery/retry and prompt/tool-result turn orchestration.
- [x] Add continuation-shot suggestions using capture time, aspect ratio and perceptual hash; keep suggestions distinct from verified groups and require an explicit save action.
- [x] Add recoverable trash and restore agent actions; permanent deletion is not exposed by the agent and trash requires explicit user intent.
- [x] Add AI Erase with manual brush masks, ML Kit text detection and local LaMa ONNX inpainting; save a separate derivative and persist version metadata in Room v10.
- [x] Bound AI Erase bitmap decoding to a maximum 4,096-pixel edge using a tested power-of-two sample size; reject invalid source dimensions before full decode.
- [x] Avoid unnecessary full-size source/mask copies by transferring temporary-mask ownership to the ViewModel; recycle the mask on completion, failure, cancellation or pre-start job cancellation.
- [x] Carry local-agent text/watermark edit prompts into AI Erase, auto-select candidate OCR regions on-device for user review, preserve the prompt in version metadata and keep the final erase/save behind explicit confirmation.
- [ ] Complete image-level acceptance for object, text and watermark removal across varied real photos and device hardware.
- [ ] Implement full prompt-driven conversational generative editing; the current agent can open the existing editor and AI Erase workflow but is not a general image-generation editor.
- [ ] Add localization/internationalization and accessibility review.
- [ ] Run final dependency, security, performance, memory and install/update checks.

**M5 exit criteria:** Each shipped feature has a real implementation, user-visible failure states and tests. Recognition completion still requires the M2 model, device and user-correction acceptance gates.

## Cross-milestone quality gates

- [ ] Every new behavior has a focused test; bug fixes begin with a failing reproduction test.
- [ ] Use repository wrappers and documented build/test commands.
- [ ] No fake IDs, mock media, simulated backup, stub AI output or untested "success" progress.
- [ ] No destructive Room migration fallback.
- [ ] No credentials, signing keys or private media in Git or logs.
- [ ] Keep `README.md`, this roadmap and the project plan aligned with actual repository state.
- [ ] Push completed changes and verify the remote branch/commit before reporting completion.

## Implementation notes and current blockers

- Room 2.8.5 schema processing currently uses KSP with Kotlin 2.3.20 / KSP 2.3.12. `kotlin-metadata-jvm:2.4.21` is added to the KSP processor path because LiteRT-LM 0.19.1 carries Kotlin 2.4 metadata. Revalidate this compatibility bridge on dependency upgrades; no KAPT fallback is configured.
- Coil 3.0.4 remains pinned in the version catalog; revisit it during the next dependency compatibility review.
- The local build sandbox runs JDK 21; GitHub Actions remains the JDK 17 CI gate. A Pixel 9 Android 15 / API 35 emulator is now available through ParallelSandbox. The Android host exposed only API 35, so API 33/34/36 runtime acceptance remains open.

## M1 — Performance Benchmarks

The app logs local Timber events prefixed with `PERF metric=`. These are measurement points, not evidence that a target has passed.

| Measure | Acceptance target | Instrumentation | Verified result |
|---|---:|---|---|
| Cold start to first visible gallery content | under 2 seconds | Process start to first non-empty Library composition | Earlier run: 2,025 ms (missed by 25 ms); latest observed run: about 1,910 ms (single run, repeatability pending) |
| MediaStore load for 1,001 images | under 5 seconds | `incremental_media_store_refresh`, item-count delta 0→1,001 | 1,063 ms — **within target**; first query was 703 ms but returned 0 rows |
| Incremental refresh (10 new items) | under 500 ms | `incremental_media_store_refresh` duration and item-count delta | Not isolated; 1,001-item load measured instead |
| Scroll frame timing | at least 95% of sampled frames within 16 ms | Android `FrameMetrics.TOTAL_DURATION`; release build cross-checked with `dumpsys gfxinfo` during a 1,001-item scroll | Optimized: 54.4% janky frames, 46 ms median; baseline: about 55% janky, 46 ms median. Both used SwiftShader software rendering — **not a hardware pass** |
| Heap at rest | under 128 MB | Runtime heap after first gallery content and scan | 14.1 MB used heap — **within target** |
| Peak heap during scroll | under 256 MB | Runtime heap samples while Library grid scrolls | 9.56 MB peak used heap — **within target** |

Run `bash tools/benchmark-gallery-scroll.sh /path/to/app-debug.apk` on a connected device; see [M1 device performance validation](docs/DEVICE_PERFORMANCE_VALIDATION.md). The script passes log samples to `tools/analyze-gallery-scroll.awk`; CI runs five fixtures covering a valid pass and four failure gates. It validates the active grid count (1,000 minimum by default), sample presence and the 95% within-16-ms target. Keep full logs and repeat at least three times after warm-up. API 33/34/36 runtime permission acceptance and real-device performance still require physical devices; no measurements are inferred from CI.

- 2026-11-20: Account 1 hardening follow-up — repository Room operations now report SQLiteException to a shared safe UI error state; media observation errors no longer crash the collector; repeated permission denial routes to Android app settings; fatal crashes persist a minimal marker and show a generic recovery dialog on next launch.
- 2026-11-20: Android 15/API35 Pixel 9 emulator smoke test found and fixed duplicate virtual-album LazyGrid keys and stale cached media rendered after all permissions were revoked. Partial access, full access, denial/settings routing, revocation and re-grant passed. Added regression tests. 1,001-photo benchmark: 2,025 ms cold start, 1,063 ms refresh to load 1,001 rows, 14.1 MB used heap after scan, 9.56 MB peak used heap during scroll; legacy Choreographer interval metric 0.0% within 16 ms (superseded; it measured vsync cadence rather than render duration); cold start missed target. API 33/34/36 remain pending.

## Change log

| Date | Change |
|---|---|
| 2026-11-29 | Added local Aura Agent chat persistence in Room schema v11, restores the latest 100 messages and provides a confirmed clear-history action; migration and retention tests cover it. |
| 2026-11-29 | Made duplicate-review Trash batches await the recoverable Trash use case; partial failures now invalidate stale scan groups and report how many copies moved. |
| 2026-11-29 | Added an ADB runner for repeatable 1,000+ item scroll checks, documented physical-device setup and wired `bash -n` validation into CI. The benchmark runner does not claim a performance pass until the 95% frame target is measured on representative hardware. |
| 2026-11-29 | Hardened the local agent tool-result handoff with allowlisted JSON schemas, bounded fields and untrusted-data framing; added a bounded 20,000-character skill import reader, model-state recovery/retry, overlap guards, three quick actions and focused regression tests. |
| 2026-11-29 | Verified the OpenCV Zoo SFace model-directory Apache-2.0 license, bundled the upstream license and attribution notice, and added a full-license viewer to Settings. Training-data provenance remains a separate review gate. |
| 2026-11-29 | Confirmed the repository's real Room v7 export was restored in commit `c24a961` (the separately uploaded `7.json` still contains a placeholder identity hash and is not used); added an explicit v7→v8 migration preservation/schema test. |
| 2026-11-29 | Fixed AI Erase source decoding to use the smallest power-of-two sample that keeps the decoded edge within 4,096 pixels, added dimension-boundary tests, and removed two redundant full-size bitmap copies by transferring mask ownership to the ViewModel with cancellation-safe cleanup. |
| 2026-11-29 | Connected Aura Agent text/watermark removal prompts to automatic on-device OCR preselection in AI Erase; retained the original prompt in version metadata and added focused routing regression tests. |
| 2026-11-29 | Aligned continuation-shot tool output with its strict payload contract: the local agent receives at most six groups and six media samples per group, while the app retains full groups for save actions. |
| 2026-11-29 | Updated the gallery action dispatcher to rethrow coroutine cancellation, preventing canceled UI tool chains from being converted into normal model results. |
| 2026-11-28 | Android verification run #171 passed all configured steps, including `:app:check`, unit tests, lint, debug APK assembly, Room v10/v7 schema checks and API 35 Room migration tests; published `aura-gallery-debug-apk` (expires 12 December 2026). |
| 2026-11-28 | M1 scroll work added bounded video-thumbnail caching, Coil memory/disk cache configuration, reusable LazyGrid content types, one-pass date grouping and Android FrameMetrics instrumentation. The optimized release measured 54.4% janky frames / 46 ms median versus about 55% / 46 ms on the unmodified baseline, both on SwiftShader; the 95% within-16-ms hardware gate remains open. |
| 2026-11-19 | M2 runtime verification: fixed MediaPipe Tasks JNI abort by disabling R8 for debug and preserving Protobuf Lite GeneratedMessageLite classes in minified builds. Android 15 emulator passed 5-item local scene analysis (0 failures), save/name, rename, remove member (3→2), merge (2 sets→1 set, 3 unique members), and app-restart persistence. Scene precision/recall evaluation and person identity embeddings remain open. |
| 2026-11-19 | M2 recognition foundation: checksum-pinned local MobileNet V3 Image Embedder, sampled video-frame scene vectors, separate ML Kit face-location detections, Room v4 persistence/migrations, similarity suggestions in People/AI Sets screens, and deterministic LSH clustering tests. Scene suggestions and face detection are not the same as validated scene sets or person identity. |
| 2026-11-19 | M2 user-managed AI Sets: Room v5 saved sets and membership records; save reviewed suggestions, rename, merge, delete, and remove individual media members. Domain regression tests cover name validation, duplicate membership, merge ordering and split behavior. Scene-precision evaluation and face identity embeddings remain open. |
| 2026-11-19 | Established v2.1 milestone order; created legacy reference branch; added project plan. |
| 2026-11-19 | Applied the uploaded Aura UI design system to Compose, bundled Instrument Serif/Manrope/JetBrains Mono with OFL licences, added all five destinations and a non-destructive tone preview. Unimplemented M2–M4 data is clearly labelled rather than shown as mock metrics. |
| 2026-11-19 | Created android/rebuild-m1; added launcher app, MediaStore/Photo Picker repository, Room favourites, permission-aware Compose grid, schema v1, six permission tests and Android CI workflow. Local debug/release/check/unit-test build passed on JDK 21. Device/API and JDK 17 CI gates remain pending. |
| 2026-11-27 | Added required debug APK artifact publication and Android API 35 emulator-backed Room migration tests for authentic schema v8→v10 and v9→v10 paths. The v7 schema remains unavailable and v7→v8 acceptance stays open until the original snapshot is recovered. |
| 2026-11-30 | Verified ToneBitmapRenderer with API 35 Android instrumentation tests for independent identity copies, source-pixel preservation and saturation-only derivative changes in GitHub Actions run [#249](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/46460137286); full export/revert remains open. |
| 2026-11-30 | Completed local-agent runtime injection
| 2026-12-01 | Reconciled the roadmap to live GitHub refs: `main` is the only live branch. Verified Android workflow run [#255](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/46466096625) passed the configured build, tests, Room schema checks and API 35 migration instrumentation; physical-device, API matrix, recognition-quality and full export/revert gates remain open.

## Status vocabulary

- **Not started** — no implementation exists in the active Android branch.
- **In progress** — implementation is underway but exit criteria are not met.
- **Blocked** — progress depends on an identified missing input or decision.
- **Done with evidence** — source is committed, automated checks pass, and milestone acceptance criteria have been verified.
