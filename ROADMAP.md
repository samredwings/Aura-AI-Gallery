# Aura AI Gallery — Implementation Roadmap

**Last reconciled:** 31 December 2026
**Active source:** GitHub main
**Product priority:** private, on-device gallery and recognition first; cloud backup remains optional and parked.

This roadmap describes the current Android source, not the historic account branches or web prototype. A checked box means the code or test exists; it does not automatically mean the milestone's real-device or product-quality exit gate has passed. The latest finding-by-finding reconciliation is the [31 December full re-audit](docs/audits/RE_AUDIT_2026-12-31.md). See also the [full reliability repair plan](docs/REPAIR_PLAN_2026-12-18.md), [13 December re-audit](docs/audits/RE_AUDIT_2026-12-13.md) and [build completion guide](docs/BUILD_COMPLETION_GUIDE_2026-12-11.md) for historical repair and acceptance evidence.

## Current repository and CI status

- Repair work is committed directly to `main`; do not create a new branch for each commit. Keep each repair wave scoped, tested and documented.
- Agent 2.0 Release 1 source checkpoint: [`a4e8d5d68541dbb7bf93e849dd3e0084bbc779e3`](https://github.com/samredwings/Aura-AI-Gallery/commit/a4e8d5d68541dbb7bf93e849dd3e0084bbc779e3). Android verification [#883](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905567) passed on that exact source SHA; supply-chain verification [#173](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905243) passed. Universal and ARM64 debug APK artifacts were uploaded. The minified release APK/AAB were build-verified but are not a signed production release.
- The workflow runs source integrity, Colab contract suites (including FFmpeg speed-ramp/PiP and inpaint-region tests), Kotlin compilation, unit tests, lint, Roborazzi visual baselines, universal debug packaging and minified release/R8 checks. Release verification checks ONNX JNI wrapper descriptors in minified DEX, confirms the ORT telemetry provider is absent, and keeps R8 mapping files as private workflow artifacts.
- Build configuration: JDK 21 in CI, Java 17 source/target compatibility, Gradle 8.13, AGP 8.13.2, Kotlin 2.3.20/KSP 2.3.12, compile/target SDK 36, Room v21 and LiteRT-LM 0.20.1. The built-in Local Agent model is Qwen3.5 0.8B.
- CI is not device acceptance. Interactive permission flows, real-device frame/memory/thermal behavior, labelled recognition/edit quality, compatible-device Qwen inference, live Colab and Hugging Face provider behavior, ONNX network capture and signed store-ready publication remain open.

### Final 31 December exact-head CI verification

- The latest CI evidence checkpoint before this documentation update is commit [`4b809e84d41407a8b5c086a8620caace40230555`](https://github.com/samredwings/Aura-AI-Gallery/commit/4b809e84d41407a8b5c086a8620caace40230555). Android verification [run #1035](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52901600032) passed all four jobs: primary verify plus API 33, 34 and 36 instrumentation. The primary job passed the direct-push Compose string-resource guard, compile/lint/unit tests, visual baselines, universal/ARM64 debug APK validation, minified release APK/AAB checks, Room schema checks and API 35 migration instrumentation.
- Supply-chain [run #323](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52901600067) passed current and base SBOM/OSV scans, previous-commit checkout, introduced dependency/vulnerability delta policy and evidence upload. The separate GitHub Dependency Review job was skipped for the push event; the custom push-delta policy passed.
- These runs verify the direct-push CI fixes. They do not close physical-device, live-provider, accessibility, branch-protection or production-signed-release acceptance. The latest subsequent commits update only the audit/README/roadmap documentation; their own push workflows must still be checked before claiming CI is green on the final documentation head.
- Full audit and evidence: [RE_AUDIT_2026-12-31.md](docs/audits/RE_AUDIT_2026-12-31.md#9-final-exact-head-verification--31-december-2026).

## 31 December 2026 — responsive navigation follow-up

- Android source checkpoint: [`b9ca725705dcc96e96ab975a01315f1116f0262f`](https://github.com/samredwings/Aura-AI-Gallery/commit/b9ca725705dcc96e96ab975a01315f1116f0262f). Comparing the source history from the earlier `6a06b731e4488dc5864c5e47779e4478ed80ce3d` checkpoint to this code checkpoint shows **11 commits ahead, zero behind**. The changes include responsive primary navigation, a pure width-selection policy with unit tests, destination saveable-state preservation, and the final `GalleryRoute` brace correction. The subsequent roadmap reconciliation changes documentation only; it does not move the Android source checkpoint.
- Navigation layout is width-aware: bottom bar below 600dp, navigation rail from 600dp to below 840dp, and expanded rail at 840dp or wider. Photos, Albums and Explore remain the primary entries; nested Explore destinations retain the Explore selected state. `GalleryRoute` uses `rememberSaveableStateHolder` keyed by destination to preserve saveable screen state when switching destinations.
- The latest commit `b9ca725` adds the missing closing brace to `GalleryRoute` in `GalleryScreen.kt`. The branch list contains only `main`; the repository is not archived.
- Android verification [run #1019](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52891763524) passed on this exact head: `verify` plus API 33, 34 and 36 instrumentation jobs. Supply-chain verification [run #307](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52891763440) also passed on the exact head. The PR-only string-resource check and introduced-dependency comparison steps were skipped on these push-triggered runs; the successful runs should not be described as PR-delta reviews.
- `main` remains unprotected and the repository rulesets endpoint returns no rulesets. Required Android verification and supply-chain status checks are therefore not enforced before pushes.
- Remaining release gates are unchanged: configure the existing signing secrets through the authorized signing-key owner; complete physical-device permissions, performance, memory and thermal trials; validate Agent/Qwen and live providers; complete labelled recognition/edit-quality, ONNX network-capture, accessibility and backup/restore evidence; then inspect the signed APK/AAB before publication.

## Earlier 31 December 2026 checkpoint — remote main re-verification

- At this earlier checkpoint, remote `main` head was [`6a06b731e4488dc5864c5e47779e4478ed80ce3d`](https://github.com/samredwings/Aura-AI-Gallery/commit/6a06b731e4488dc5864c5e47779e4478ed80ce3d). Comparing from the 29 December audited Android source checkpoint `58917fe3d085005f645bc97b9db978df3327fcc5` shows eight commits ahead and zero behind. The compared file set is documentation-only: `README.md`, `ROADMAP.md`, `docs/PROJECT_PLAN.md`, `docs/SUPPLY_CHAIN_HARDENING.md` and the 29 December audit record. No Android application source changed in those eight commits.
- Android verification [run #1008](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52358467488) passed on the exact current `main` SHA. The `verify` job and API 33, 34 and 36 instrumentation jobs all completed successfully; API 35 instrumentation is part of `verify`.
- Supply-chain verification [run #296](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52358467432) passed on the same SHA, including resolved CycloneDX SBOM generation, license-map extraction, OSV scanning and evidence upload. The PR-base comparison and introduced-dependency review steps were skipped because this was a push event; this run is not evidence of a PR dependency-delta review.
- Run #1008 produced universal and ARM64 debug APK artifacts and API 33/34/35/36 instrumentation diagnostics. The signing-preparation log explicitly reports all four stable signing secrets absent: `AURA_RELEASE_KEYSTORE_BASE64`, `AURA_RELEASE_STORE_PASSWORD`, `AURA_RELEASE_KEY_ALIAS` and `AURA_RELEASE_KEY_PASSWORD`. Debug APKs therefore use the temporary runner key; minified release outputs are unsigned validation builds, not production-signed releases. No GitHub Release is currently published.
- The GitHub branch response reports `main` as unprotected, and the repository rulesets endpoint returns an empty list. Required status-check enforcement is therefore not configured on the current branch.
- This is a remote branch/CI/documentation reconciliation, not a new Android source audit. The code-level audit evidence remains anchored to `58917fe`; the eight later commits did not change Android source.
- Next execution order: (1) repository owner enables `main` protection/rules with Android verification and supply-chain checks required; (2) authorized signing-key owner configures the four existing Actions secrets and verifies the documented certificate fingerprint; (3) complete physical-device permission/performance/memory/thermal and Agent/Qwen acceptance; (4) complete labelled recognition/edit-quality, ONNX network-capture, live-provider, accessibility and backup/restore evidence; (5) inspect the final signed APK/AAB contents and signatures before publication. Do not place signing material in source control, artifacts or chat.

## 29 December 2026 — exact-main verification and release acceptance

- Current source checkpoint: [`58917fe3d085005f645bc97b9db978df3327fcc5`](https://github.com/samredwings/Aura-AI-Gallery/commit/58917fe3d085005f645bc97b9db978df3327fcc5), merge commit for PR [#31](https://github.com/samredwings/Aura-AI-Gallery/pull/31). Android verification [run #1000](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52233484215) and supply-chain [run #1000](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52233484345) both passed on this exact SHA.
- Android `verify` passed, including API 35 connected instrumentation, and the API 33, 34 and 36 instrumentation jobs all passed. Each API report recorded 93 tests, 0 failures, 0 errors and 1 skipped. The host-side media-permission controller passed six permission states on API 33 and seven states on API 34–36; instrumentation itself reads grants without revoking its own app permissions.
- Universal and ARM64 debug APK archives were uploaded. The minified release APK/AAB build and ONNX/JNI/R8 checks passed, but the main-push job warned that all four stable signing secrets are absent. Debug artifacts therefore use the temporary runner key and release outputs are unsigned validation builds, not production-signed deliverables. The tag-triggered signed-release workflow remains a separate gate.
- The exact-SHA supply-chain workflow generated the resolved CycloneDX SBOM, license map and OSV scan; evidence artifact `aura-supply-chain-evidence-287` was uploaded. The normalized aggregate findings contain five HIGH package/version records across two advisories and zero CRITICAL records. The affected protobuf and Guava coordinates remain subject to configuration/dependency-path and release-runtime reachability triage; aggregate SBOM presence alone does not establish APK inclusion.
- Optional CLIPSeg text-guided mask proposals are implemented with explicit upload consent, bounded/recompressed previews, Keystore-backed token storage, pinned-host response validation and redirect blocking. Live Hugging Face inference and real-photo mask quality are not CI-proven. This is a remote mask proposal, not a local/offline segmentation model.
- CI is green but is not device acceptance. Physical-device performance/memory/thermal trials, interactive permission flows, Agent/Qwen inference and recovery, labelled recognition/edit quality, live provider behavior, ONNX network capture, accessibility, backup/restore and signed publication remain open. The previous API 35 emulator scroll result is not physical-device evidence.
- Previous repository-settings inspection (28 December) found no `main` branch protection/ruleset requiring status checks. No settings were changed during this documentation pass; configure required Android and supply-chain checks separately.


## Historical snapshot — 24 December 2026 — AURA-11/AURA-12 integration

- Merged PR #27 adds AURA-11 device snapshot/evidence/gfxinfo tooling and AURA-12 strict Gradle dependency verification, resolved CycloneDX SBOM, OSV scanning, license extraction and dependency-delta policy checks. PR #26 supplies the preceding security/media, backup/recovery and CI contract remediation.
- Android run #719 passed on exact main SHA `279c326cc26be91660c98c2781c697b60b45fc00`: compile/test/lint, Roborazzi baselines, debug/release APK/AAB checks, Room schemas v7/v15/v18/v19/v20/v21, API 35 migration instrumentation and API 34/API 36 instrumentation.
- Supply-chain run #9 passed on the same SHA, including supply-chain policy/evidence tests, strict Gradle dependency verification, resolved CycloneDX generation, license extraction, OSV scan and evidence upload.
- At the historical 24 December integration checkpoint, the aggregate OSV inventory contained 84 package/version records (2 critical, 38 high, 40 medium, 4 low). This is historical baseline data, not the current scan or a runtime reachability determination. See the 29 December checkpoint above for the later exact-main scan and remaining dependency triage.
- AURA-11 tooling is integrated; physical PERF-01/MEM/permission/Agent/provider/network/accessibility/backup/signing acceptance remains external and open. The historical API 35 emulator scroll benchmark still misses the 95%-within-16-ms gate and cannot substitute for physical-device evidence.



## 20 December 2026 — Cross-audit remediation

- Added narrow R8 keep rules for ONNX Runtime JNI wrappers and an APK-level release contract that inspects minified DEX class descriptors. Removed the ONNX telemetry Android initializer from manifest merging and set `ORT_DISABLE_TELEMETRY=1` before the application initializes ONNX Runtime. A device network capture is still required to verify actual outbound traffic.
- Kept LiteRT-LM's native tool conversation alive while approved actions return manual ToolResponse messages. Dismissing a pending native proposal now closes that unresolved session and rebuilds the conversation from saved chat history. Regression tests cover approval-threshold and session-reset behavior.
- Repaired Colab contracts: PiP ffprobe captures display-matrix and legacy rotation metadata; the FFmpeg 8 integration fixture creates an actual display rotation; multipart body cap is 192 MiB; AI Erase inpainting uses a padded mask crop and composites only reviewed pixels back onto the full-resolution frame; results are lossless PNG and over-limit output is rejected. The audio-mux contract scopes its check to the source-audio mux command.
- Corrected API 26–28 legacy MediaStore write permission requests and replaced synchronous SharedPreferences commit/check in operation persistence with apply. Leaving AI Erase clears pending review state and suppresses late cancellation errors.
- Release CI pins NDK 30.0.16248370 and CMake 3.22.1, runs Python media contract suites and retains mapping.txt as a private 14-day artifact. Process memory snapshots include Java heap, native heap and PSS.
- These source fixes do not close physical-device performance, live provider, ONNX network-capture or signed-release acceptance.

## 13 December 2026 — Re-audit snapshot

- Local validation on source checkpoint `2eddfdc`: 501 debug unit tests, 501 release unit tests and 57/57 connected Android instrumentation tests passed on API 35. `:app:check`, `:app:lintDebug`, debug/release APK assembly and release AAB assembly passed. GitHub run #492 was pending; remote CI must be checked against the exact latest commit.
- Fixed a cold-start Compose crash by switching the launch overlay to a supported vector drawable; a dedicated `MainActivityStartupTest` covers the first Compose frame.
- Video keyframe indexing now uses a persisted round-robin cursor and 100-URI batches; the active video/stage and first skip/error reason are surfaced. A real MP4 integration test exercises MediaMetadataRetriever and the packaged scene-embedding model.
- Photo Picker URIs are retained only when a read permission is actually persisted; otherwise a private copy is kept and exposed to sharing through FileProvider. A device test proves the copy decodes through Coil.
- Refresh telemetry now queries the Room count directly instead of reading a potentially stale StateFlow snapshot. See [the December 13 benchmark report](docs/performance/scrolling-1000-items-2026-12-13.md): the API 35 x86_64 emulator failed the 95%/16-ms frame gate; physical-device acceptance remains open.
- Optimize permanently deletes only reviewed MediaStore-backed duplicate copies and requires both an in-app confirmation and Android's system approval. The Agent itself remains blocked from direct delete operations.
- Settings provides password-encrypted local Room database export/restore; original media bytes are not included. Cloud backup/provider sync is intentionally parked, not represented as implemented.


## M0 — Android build foundation

**Status: Done with evidence for the current Android build pipeline.**

- [x] Keep a checked-in Gradle 8.13 wrapper.
- [x] Build the Android application with AGP 8.13.2 and Kotlin 2.3.20; use JDK 21 in CI with Java 17 bytecode compatibility.
- [x] Use one :app module, Hilt, Jetpack Compose and Room.
- [x] Keep the application ID ai.sakana.aura.gallery and SDK floor at API 26.
- [x] Add GitHub Actions build, lint, unit-test, debug APK and minified release APK jobs.
- [x] Upload universal and ARM64 debug APK artifacts from pull requests and main pushes (14-day retention).
- [x] Add a tag-triggered signed-release workflow; GitHub signing secrets and first tagged release remain required for publication.
- [x] Generate the Android version code/name from the GitHub Actions run number with a local development fallback.
- [x] Commit the authentic Room v7 migration baseline and current generated Room schema v21; retain intermediate versioned snapshots required by migration tests.
- [x] Make CI fail when schema generation changes a tracked snapshot or produces an uncommitted schema.

The main-push verification workflow builds a minified unsigned release APK for R8 validation. The ONNX release contract inspects minified DEX descriptors and merged manifest telemetry configuration. R8 mapping.txt is retained as a private workflow artifact, not a public GitHub Release asset. A separate version-tag workflow signs and publishes a release APK when the documented GitHub signing secrets are configured.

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
- [x] Run the connected instrumentation suite on API 34 and 36 emulators serially in GitHub Actions; API 33 legacy/scoped-media permission resolution remains covered by the main pure-policy unit suite.
- [ ] Verify interactive media permission acceptance on API 33, 34 and 36 devices (prompt, partial picker, denial/settings routing, revoke and re-grant).
- [ ] Run three or more warm physical-device performance passes on representative Android hardware and meet the 95% within-16-ms frame target.

**M1 exit criteria:** real media remains visible under permitted access, 1,000+ items scroll without stutter/OOM, favourites survive restart, API 33/34/36 permission flows pass, and physical hardware meets the frame target. The emulator-only measurements below do not close these gates.

## M2 — On-device recognition, AI Sets and People

**Status: Core pipeline and user review actions are implemented; recognition-quality acceptance remains open.**

### Scene and video analysis

- [x] Download the pinned MediaPipe MobileNet V3 Small float32 model and verify its SHA-256 before packaging.
- [x] Generate normalized scene feature vectors locally for photos.
- [x] Sample at most three evenly spaced video frames for initial scene analysis, enforce initial-analysis limits of 500 MB / 10 minutes, and aggregate frame features.
- [x] Add a separate resumable keyframe index using round-robin batches of up to 100 video URIs, a persisted last-completed URI, per-video stage reporting and first failure/skip diagnostics.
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
- [x] Permanently delete selected MediaStore-backed duplicate copies only after explicit in-app review and Android system approval; picker/app-private URIs are rejected.
- [x] Revalidate requested URIs against the currently visible library before the delete request; cancel safely on denied system approval and refresh after completion/partial deletion.
- [ ] Test large-library duplicate scan time and memory on representative devices.

### Tone editing and export

- [x] Persist brightness, contrast, saturation and warmth in Room edit history.
- [x] Support named presets and active edit-history actions.
- [x] Use a shared ColorMatrix rendering path for preview and exported derivatives.
- [x] Support rotation/crop options, JPEG quality and destination folder settings.
- [x] Write output via MediaStore with IS_PENDING until the export is complete; delete incomplete output on failure.
- [x] Preserve transparency in edited derivatives by exporting alpha-bearing bitmaps as PNG; retain JPEG for opaque bitmaps.
- [x] Add progress reporting and move bitmap work off the main thread.
- [x] Preserve source pixels for identity edits in Android bitmap-level tests and prove saturation edits only change the derivative.
- [x] Add and execute a real-MediaStore export instrumentation test for a distinct derivative, IS_PENDING publication, readable output, unchanged source pixels and transparent PNG alpha (passed on API 35 emulator).
- [x] Show the Room-backed per-photo version list from the media viewer, including operation, timestamp, model and saved prompt metadata.
- [x] Restore a prior photo derivative as a separate MediaStore copy, then record a RESTORE_VERSION history entry; protect both the original URI and selected prior-version URI against collisions.
- [x] Add and execute a MediaStore round-trip instrumentation test for restored-byte equality, new-row publication, retained original/prior bytes and the appended history record (passed on API 35 emulator).
- [x] Apply source EXIF orientation to decoded pixels before editor rotation/crop; normalize the derivative orientation tag after pixel transforms.
- [x] Cover all eight EXIF orientation matrix mappings with unit tests and verify a JPEG with EXIF 90° plus editor 90° exports as the correctly composed 180° pixel result on API 35.
- [x] Transfer decoded-bitmap ownership explicitly when applying EXIF orientation in AI Erase, dHash and scene recognition; transformed sources are recycled even if transform creation fails, while no-op orientation leaves source ownership with the caller.
- [ ] Verify MediaStore export and version restore on a physical device, and complete interactive version-history acceptance.
- [ ] Verify EXIF, orientation and optional edit metadata behavior on a varied physical image corpus (including mirrored orientations and metadata edge cases).

**M3 exit criteria:** exact same-byte files are detected, recompressed copies are similar rather than exact, exports appear in the system gallery, and revert never overwrites or degrades the original.

## M4 — Optional cloud import, export and backup

**Status: Cloud provider sync is parked / not started. Manual password-encrypted local Room backup/restore is implemented in Settings; it contains Aura database state and metadata, not original photo/video bytes.**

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

**Status: Local-agent and AI Erase vertical slices are implemented. Agent 2.0 Release 1 is committed and exact-SHA CI-verified; physical-device, live-provider, quality and production-signing acceptance remain open.**

- [x] Add Qwen3.5 0.8B local chat through LiteRT-LM 0.20.1 on CPU.
- [x] Parse model responses through a strict tool allowlist with bounded fields and payload sizes.
- [x] Persist the latest chat history in Room; restore the latest 100 messages and cap stored history.
- [x] Persist proposed tool actions in Room and restore unapproved proposals after process restart.
- [x] Require explicit approval from an action-review card before dispatch; allow explicit discard and atomically consume the proposal before execution so restored actions are never auto-replayed.
- [x] Preserve Room-generated message IDs and timestamps in chat rows; key the LazyColumn by stable IDs.
- [x] Split the chat surface into reusable AgentThread and AgentComposer composables.
- [x] Add pinned/free thread scrolling with an unseen-message count and Jump to Latest control.
- [x] Add a persistent Ask Aura launcher and a collapsed/partial/expanded gallery chat surface.
- [x] Add a Kotlin truncation/integrity guard and regression tests before Android compilation in CI.
- [x] Import Markdown/text skills as untrusted guidance; do not execute downloaded scripts or arbitrary code.
- [x] Limit skill reads and enabled skill context.
- [x] Add local search/open/navigate/analyze/duplicate/edit/continuation/trash/restore/settings actions.


### Agent 2.0 — Release 1 execution foundation
- [x] Compile a single capability registry for the existing 15 allowlisted tools, including argument schemas, execution class, risk, approval and postcondition.
- [x] Parse tool arguments into typed requests and action/search/continuation/failure outputs into typed result contracts while preserving the existing JSON envelope.
- [x] Execute approved multi-action plans in order; persist per-step state and stop on failure, editor handoff or separate remote confirmation.
- [x] Persist step progress in the existing operation ledger with V1 decode compatibility; recover interrupted work without replay.
- [x] Bind remote-upload consent to operation, provider, source digest, reviewed mask/auxiliary inputs, effect parameters, byte ceiling and short expiry; consume it once.
- [x] Return opaque app-owned media references to the model instead of raw content URIs; re-check permission-filtered access before resolving.
- [x] Pass exact-source Android CI run [#883](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905567), including API 34 and API 36 connected instrumentation; supply-chain run [#173](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905243) passed.
- [ ] Complete physical-device acceptance for permissions, lifecycle recovery, plan UI, consent expiry/change rejection, latency, memory and thermal behavior.
- [ ] Complete live Colab consent/upload/failure/cancellation acceptance and signed production install/update verification.

Specialist LLMs and parallel model agents remain out of Release 1. The Release 2 foundation uses deterministic Kotlin specialists rather than additional model sessions; new AI media engines remain disabled until implemented and validated.

### Agent 2.0 — Specialist execution (Release 2 foundation)

- [x] Assign all 15 approved tools to exactly one deterministic specialist.
- [x] Extract media discovery/navigation/index refresh into the Media Discovery executor.
- [x] Extract face/scene analysis and duplicate scans into the Library Intelligence executor.
- [x] Extract AI Erase and tone-editor handoffs into the Photo Editing executor.
- [x] Extract Video Studio handoff into the Video Editing executor.
- [x] Extract continuation sets, recoverable trash and restore into the Collections & Recovery executor.
- [x] Extract settings navigation into the Settings executor.
- [x] Extract bounded, separately confirmed web queries into the Web Research executor.
- [ ] Add photo enhancement/restoration or video lighting/face-segmentation tools only after a real engine/provider, approval contract and end-to-end tests exist.
- [ ] Complete physical-device and live-provider acceptance before treating the full Agent 2.0 workflow as release-ready.

See [the specialist routing implementation note](docs/AGENT_2_0_SPECIALIST_ROUTING_2026-12-24.md). Specialist modules are deterministic Kotlin execution boundaries, not separate LLM instances. Existing approval, opaque-reference, non-destructive edit and exact-upload-consent gates remain authoritative. No new media-processing capability is advertised by this routing work.
- [x] Keep continuation-shot groups as suggestions and require explicit save.
- [x] Use a confirmation step for trash; do not expose permanent deletion through the agent.
- [x] Add local LaMa ONNX inpainting with brush-selected masks.
- [x] Implement and unit-test the Android Colab `/v1/edit` multipart transport, bounded uploads/responses, health parsing and HTTP error handling.
- [x] Wire the Colab transport into the editor's selected-image/reviewed-mask flow with an explicit On-device / Colab GPU choice; bound each upload to 15 MiB, require mask-aligned response dimensions, and save the result as a separate MediaStore derivative with Room version metadata. The local LaMa path remains independent and cloud failures never silently fall back to local inference.
- [x] Declare the required Android dataSync foreground-service type for WorkManager model downloads; verify both LaMa and Qwen downloads on Android 15.
- [x] Refresh the Room-backed gallery index immediately after AI Erase publishes a derivative.
- [x] Use on-device OCR to suggest text/watermark regions for review.
- [x] Configure Qwen3.5 ThinkingConfig with a bounded 256-token thinking budget and the documented sampling settings for structured chat.
- [x] Route explicit Settings commands deterministically so the app performs navigation rather than relying on small-model tool selection.
- [x] Bound AI Erase bitmap decode size and clean temporary masks on success, failure and cancellation.
- [x] Release AI Erase preview bitmaps on screen/image disposal while reference-counting active OCR/inpainting jobs; defer recycle until all leases release and cover lifecycle races with unit tests.
- [x] Save edited media as a separate derivative and persist operation/prompt/model/version metadata in Room.
- [x] Gate Qwen3 downloads and inference on at least 4,096 MiB device RAM, 256 MiB app heap and `arm64-v8a` / `x86_64` ABI support.
- [x] Gate LaMa downloads and inference on at least 3,072 MiB device RAM, 192 MiB app heap and `arm64-v8a` / `x86_64` ABI support.
- [x] Enforce compatibility in the model manager and again inside the WorkManager download worker; explain unsupported configurations in the UI.
- [x] Verify cached Qwen/LaMa model files against their catalog SHA-256 before runtime use; perform hashing on IO and memoize verified file fingerprints to avoid repeated large reads.
- [x] Add unit tests for RAM boundaries, app-heap boundaries, missing RAM data and 32-bit-only devices.
- [ ] Evaluate AI Erase quality for objects, text and watermarks on a labelled real-photo set.
- [ ] Validate model download and inference across supported device/memory classes.
- [ ] Add accessibility and localization reviews.
- [ ] Complete dependency, security, privacy, memory, performance and install/update reviews.
- [x] Add Hugging Face Inference text-to-image and Fal image-to-video workflows with encrypted token storage, explicit cloud consent, live provider-mapping validation, bounded request/result handling and non-destructive MediaStore output with source lineage; see `docs/IMAGE_STUDIO.md`.
- [ ] Implement general prompt-driven image-to-image editing, variation and provider-backed inpainting only as a separate scope; the current Image Studio adapter is text-to-image only.

### Local model device-compatibility policy

The current runtime gate uses `ActivityManager.MemoryInfo.totalMem`, `ActivityManager.memoryClass` and `Build.SUPPORTED_ABIS`. Qwen3 0.6B requires at least 4,096 MiB reported device RAM and a 256 MiB app heap; LaMa requires 3,072 MiB and a 192 MiB app heap. Both models require `arm64-v8a` or `x86_64`. Unknown RAM and unsupported ABIs fail closed. These are conservative eligibility heuristics, not measured inference-performance guarantees; physical-device download, initialization, memory, thermal and latency validation remains open. See [model device compatibility](docs/MODEL_DEVICE_COMPATIBILITY.md).

## M6 — Generation Intelligence foundation (staged feature)

**Status: Initial local workflow implemented on 3 December; automatic generation recognition is not complete.** This stage is intentionally separate from personal-photo M2 face recognition.

- [x] Preserve existing MediaStore, Room, scene recognition, People and AI Set pipelines.
- [x] Add Room v12 generation provenance records with optional parent, provider/model/job, optional prompt/hash/seed and metadata-trust label.
- [x] Add typed `media_relationships` with evidence source, bounded raw score, algorithm version and review state.
- [x] Add user-managed fictional-character profiles and membership separate from personal `person_clusters`.
- [x] Add user-selected supporting and primary character reference images, stored as links to existing library assets with a single primary reference per character and reversible removal.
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
- [x] Build bounded, user-triggered video keyframe/scene-change indexing (up to six 224px frames per video; 100 videos per run) stored as visual features on the parent-video row; this is scene context, not character identity.
- [ ] Add labelled changed-face variations, unrelated look-alikes, outfits/styles, false-merge/false-split and user-correction evaluation.
- [ ] Complete privacy, licensing, cache/encryption, memory, battery and physical-device validation.

**M6 boundary:** supported PNG metadata import, user-managed fictional-character groups, explicit primary/supporting reference images, manual lineage, Smart Collections and bounded on-device video keyframe indexing are implemented. The video index stores scene/composition features on existing video rows; it does not identify fictional characters. Imported metadata remains untrusted until explicitly confirmed; visual similarity is not identity proof. Automatic fictional-character matching, a dedicated subject descriptor model, changed-face false-merge/false-split evaluation and physical-device resource validation remain open. See `docs/GENERATION_INTELLIGENCE.md`.

## M7 — NCNN Aura Vision Engine

**Status: In progress — Wave 0 and the Wave 1 native runtime foundation are implemented and locally validated. Physical-device Vulkan/performance acceptance and user-facing model features remain open.**  
**Detailed plan:** [NCNN Upgrade Blueprint](docs/NCNN_UPGRADE_BLUEPRINT.md).

- [x] Review the Awesome-NCNN catalogue and inspect candidate Android/model repositories.
- [x] Define NCNN as an additive vision runtime; preserve LiteRT-LM, MediaPipe, ML Kit and ONNX Runtime.
- [x] Add a pure Kotlin, fail-closed device/model execution policy with Vulkan selection only after a native capability probe and CPU fallback.
- [x] Add focused JVM tests for runtime availability, ABI, RAM, app heap, Vulkan selection and CPU preference.
- [x] Pin the official Tencent NCNN 20261020 Android Vulkan package, release asset and published archive SHA-256; record upstream license/provenance.
- [x] Add a Gradle download/extract task with SHA-256 validation, safe archive-root/path handling and ABI-specific CMake package resolution; keep binaries in the build directory, not Git.
- [x] Add the JNI bridge, lazy native version/CPU/Vulkan probe, R8 keep rule and Android instrumentation smoke test. Full model-session lifecycle support remains open.
- [x] Build and package the NCNN bridge for `arm64-v8a`, `armeabi-v7a` and `x86_64` in both debug and minified release variants.
- [x] Run `:app:check` and `:app:lint`; debug and release JVM suites each passed **319/319** with zero failures.
- [x] Compile the NCNN Android instrumentation test and pass **40/40** connected tests on an Android 15 / API 35 x86_64 emulator, including the native runtime probe.
- [x] Install and launch the debug APK on the API 35 emulator; the app process remained alive and the checked AndroidRuntime log window had no fatal startup exception.
- [ ] Verify the NCNN Vulkan path on physical ARM64 Adreno and Mali devices, including a real positive device count, CPU fallback and driver-failure behavior.
- [ ] Add the separate NCNN model catalog/download manager with per-file SHA-256, license/provenance metadata and atomic installation.
- [ ] Prototype single-frame portrait/foreground segmentation behind a disabled feature flag, after model-weight rights are cleared.
- [ ] Evaluate Android super-resolution as the second feature; do not port a desktop executable unchanged.
- [ ] Evaluate low-light/dehaze models only after the first feature passes quality and device gates.
- [ ] Defer video interpolation until still-image inference, lifecycle and thermal behavior are accepted.
- [ ] Complete labelled quality evaluation, physical-device profiling, privacy review and non-destructive MediaStore export acceptance.

**M7 guardrail:** the native runtime can be loaded and probed, but no NCNN model is currently downloadable or executable as a user-facing feature. A feature is not marked done when its library links; it must also pass model provenance/licensing, golden-vector, labelled-quality, physical-device and derivative-export checks.

## Cross-milestone quality gates

- [ ] Add a focused regression test for every new behavior; start bug fixes with a failing reproduction when behavior is broken.
- [x] Use the committed Gradle wrapper and documented checks.
- [ ] Never claim fake IDs, mock media, simulated backup or untested success as working product behavior.
- [x] Keep Room migrations explicit; no destructive migration fallback.
- [ ] Never commit credentials, signing keys, private media or user tokens.
- [x] Keep README and this roadmap aligned with the active main source checkpoint and acceptance status; recheck after each subsequent integration wave.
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
| 2026-12-24 | Aura Agent 2.0 Release 1 source checkpoint `a4e8d5d` passed exact-SHA Android verification #883, including compile/lint/unit tests, Compose baselines, debug and minified release packaging, Room schema/migration checks, and API 34/API 36 instrumentation. Supply-chain run #173 passed. Physical-device, live-provider and production-signing acceptance remain open. |
| 2026-12-10 | Reconciled the active roadmap and audit report against the latest green application-source revision `6569ea0`. GitHub Actions run #355 passed all three jobs (`verify`, API 36 instrumentation and API 34 instrumentation); current main remains the only live branch. Physical-device, live Colab and signed-release acceptance remain separate open gates. |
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
| 2026-12-04 | Added Room v13 persistence for Local Agent action proposals, restored unapproved proposals after process death, removed automatic Compose-effect dispatch, and introduced explicit approve/discard review with atomic single-consumption. The v12→v13 migration is covered by API 35 instrumentation tests; runtime device execution remains subject to CI. |
| 2026-12-06 | Expanded GitHub Actions with a connected instrumentation matrix for API 33, 34 and 36, complementing the existing API 35 run. The full 32-test instrumentation suite also passed locally on an API 35 Pixel 9 emulator, including MediaStore export, full Room migration chain, pending-action restoration/single-consumption and Generation Intelligence DAO tests. Interactive permission acceptance and physical-device performance remain open. |
| 2026-12-07 | Added per-photo version history to the media viewer and a restore-as-new-copy flow. The copy streams bytes through the atomic IS_PENDING writer, refuses to reuse the original or selected derivative URI, and appends a RESTORE_VERSION history record. Added metadata unit tests, DAO ordering coverage and an API 35 MediaStore round-trip instrumentation test; the instrumentation suite compiles, but API 35 device execution is pending emulator capacity. Also serialized the API 33/34/36 CI matrix behind the primary API 35 job after concurrent emulator jobs exhausted ADB/emulator capacity. |
| 2026-12-07 | Strengthened export/restore serialization with a true eight-thread contention test. Updated CI scheduling to use a repository-wide workflow concurrency group and a serial API 34/36 instrumentation matrix; API 33 permission policy remains covered by unit tests because its emulator failed during boot/ADB setup before Gradle tests started. Interactive API 33 permission acceptance remains open. |
| 2026-12-07 | Executed all 34 Android instrumentation tests on an API 35 Pixel 9 emulator. The MediaStore restore round-trip passed, proving a newly published, byte-identical restored copy, unchanged original and prior derivative bytes, and a persisted RESTORE_VERSION history row. The debug APK installed and launched without a fatal app exception. Physical-device validation and interactive version-history acceptance remain open. |
| 2026-12-07 | Fixed tone-edit EXIF composition: when the user rotates or crops a photo, Aura first applies the source EXIF orientation to the decoded pixels, then applies the requested editor transform and writes normalized output orientation. All eight EXIF transform mappings are unit-tested; a MediaStore JPEG with EXIF rotate-90 plus editor rotate-90 passed the API 35 quadrant/pixel integration test. Full API 35 instrumentation passed 35/35; debug and release unit suites passed 291/291 each, lint and app:check passed, and debug/release APKs assembled. A varied physical-photo corpus remains open. |
| 2026-12-07 | Reused the shared eight-state EXIF transform in AI Erase image loading, scene analysis and perceptual duplicate hashing. Added a MediaStore regression proving an EXIF-rotated JPEG and the same image with physically rotated pixels produce the same dHash; the test was RED before the fix and GREEN after it. Full API 35 instrumentation passed 36/36, debug/release unit tests passed 291/291 each, lint, app:check and debug/release APK assembly passed, and the updated debug APK installed/launched on the API 35 emulator without an app fatal exception. Physical-device and varied-photo-corpus acceptance remain open. |
| 2026-12-07 | Added actual-pixel API 35 coverage for all eight EXIF orientation states (normal, horizontal/vertical mirror, 180°, transpose, 90° clockwise, transverse and 270°). The expected output dimensions and six-color pixel order passed for every state. The full connected suite is now 37/37 green; this supplements the existing matrix unit tests and MediaStore rotation/dHash round-trip tests. Physical-device photo-corpus validation remains open. |
| 2026-12-07 | Added reference-counted preview bitmap leases to AI Erase. Screen/photo disposal now requests cleanup; OCR and inpainting hold leases until their asynchronous jobs complete, after which the preview is recycled exactly once. The disposed-resource history uses weak identity references so it does not retain recycled bitmap objects. Five unit tests cover immediate, deferred, multi-user, duplicate-request and unbalanced-release behavior. Full API 35 instrumentation remained 37/37, debug/release unit suites passed 296/296 each, lint and app:check passed, and debug/release APKs assembled. |
| 2026-12-07 | Added an ownership-transferring EXIF helper for AI Erase, dHash and scene recognition: when pixels are transformed, the decoded source is recycled in a finally path even if Bitmap.createBitmap fails; normal/undefined orientation returns the original untouched. API 35 ownership tests passed, and the complete connected suite passed 39/39. Debug/release unit suites passed 296/296 each; lint, app:check and debug/release APK assembly passed. |
| 2026-12-08 | Hardened continuation-shot access with a shared permission-snapshot policy, Agent-visible group bounds and save-time URI revalidation. AI Set writes now await Room commit; the review dialog shows progress and retains selection after failure. Android partial-media grants now filter by permitted collection, hide cached rows during allow-list refresh, invalidate stale rows when access is narrowed and fail closed if a selected-only collection cannot be revalidated. Colab connect/health requests are cancellable on background/disconnect with stale-generation suppression. Split health/upload/inference timeouts and disabled automatic POST retries. Full debug unit suite passed 308/308, API 35 connected instrumentation passed 39/39 on each of two emulator instances (78 executions), the debug APK installed/launched without a fatal startup exception, lint reported 0 errors/76 warnings, and debug/minified release APKs plus Android-test compilation passed. Release remains unsigned without signing credentials; live Colab, physical-device and Compose interaction acceptance remain open. See `docs/releases/2026-12-08-hardening.md`. |
| 2026-12-04 | Fixed Local Agent streaming when `actions` precedes `message`, with bounded JSON scanning and split-chunk regression tests. Transparent image exports now use PNG while opaque exports remain JPEG; the MediaStore instrumentation test verifies alpha preservation and uses unique timestamped source names. Debug/release unit tests, `:app:check`, lint, debug/release APK builds and instrumentation-test compilation passed locally. Cached Qwen/LaMa model files are now SHA-256-verified before runtime use, with hashing moved to IO and successful file fingerprints cached. Device instrumentation execution was unavailable in the sandbox; GitHub Actions run #296 passed the streaming/export commit, while run #298 was pending for the cached-model integrity commit. |

## 16 December 2026 — Android AI runtime architecture

- [x] Inspect the live `main` branch and reconcile the AI runtime proposal with the existing Android architecture.
- [x] Record the distinct roles of LiteRT-LM, LiteRT CompiledModel, NCNN, ONNX/LaMa, Colab and the proposed LiteLLM gateway.
- [x] Confirm that NCNN runtime packaging/JNI probing exists but its model catalog is empty and no user-facing NCNN inference session is exposed.
- [x] Define Android-first implementation waves, capability contracts, remote-consent rules, licensing gates and device-quality acceptance in `docs/ANDROID_AI_RUNTIME_ARCHITECTURE.md`.
- [x] Implement and test the pure provider capability/routing policy with granular image/video operations, local-first Auto routing, strict offline-only routing and per-job remote consent.\n- [ ] Implement the provider-neutral image/video job lifecycle, cancellation, progress and result-import contract.
- [ ] Prototype one licensed LiteRT CompiledModel vision task and compare it against the current baseline on physical Android devices.
- [ ] Implement the first NCNN model session and one end-to-end local feature only after model conversion, license and golden-vector review.
- [ ] Build the Aura-owned backend contract for optional LiteLLM routing; validate image editing against a real provider/model before exposing it.
- [ ] Add video provider integration only after a concrete video-edit endpoint, asynchronous job lifecycle and temporal-quality tests are verified.

**Scope note:** LiteLLM is not embedded in the Android app and does not itself edit media. It is an optional remote AI gateway. LiteRT is an on-device inference runtime, not an editor; task-specific models and media pipelines remain necessary. See [Android AI Runtime Architecture](docs/ANDROID_AI_RUNTIME_ARCHITECTURE.md).

## Status vocabulary

- **Not started:** no implementation exists in active main.
- **In progress:** implementation exists but exit criteria are not met.
- **Blocked:** an identified external input, decision or platform constraint prevents progress.
- **Done with evidence:** implementation is committed and the relevant acceptance criteria are supported by

## 7 December 2026 — Photos, Explore and Agent workflows

- [x] Refresh Photos with an editorial library header and horizontal one-tap media filters.
- [x] Add the Explore workspace with live library counts and direct routes into People, AI Sets, Generation Intelligence, Optimize, Recently Deleted, Settings and Aura Agent.
- [x] Surface continuation-shot suggestions as a reviewable workflow; intersect groups with currently visible photos and require an explicit named confirmation before saving an AI Set.
- [x] Add latest-photo shortcuts into the existing AI Erase and tone editor flows.
- [x] Refine the Agent workspace status header without weakening its persisted action-approval step.
- [x] Accept canonical explicit HTTPS `:443` Colab tunnel URLs and monitor bridge health on resume / once per foreground minute.
- [x] Report and retry Android encrypted-preferences initialization failures without falling back to plaintext credential storage.
- [x] Move Colab health and inpainting requests to a singleton injected OkHttp client with pooled connections, bounded timeouts, retries and redirects disabled.
- [x] Add transport, endpoint, lifecycle-policy and network-configuration regression tests.
- [ ] Complete physical-device UI/touch acceptance and a live Colab GPU session test.

Verification through 8 December: the hardening follow-up passed 309/309 debug unit tests and 39/39 connected instrumentation tests on Android 15/API 35; lint reported 0 errors and 76 warnings; debug and minified release APKs plus Android-test compilation passed. R8 still reports non-fatal Kotlin metadata compatibility warnings. The release APK remains unsigned without protected signing credentials. Physical-device, live Colab and Compose interaction acceptance remain open. See [`docs/releases/2026-12-07-ui-and-agent-workflows.md`](docs/releases/2026-12-07-ui-and-agent-workflows.md) and [`docs/releases/2026-12-08-hardening.md`](docs/releases/2026-12-08-hardening.md).

- [ ] Complete provider live-call, LocalDream/Space, fictional-character identity, physical-device and signed-release acceptance for the 8 December integration.

- [x] Room v14 adds `generation_character_references` through an additive v13→v14 migration; original MediaStore assets are not copied.


## 15 December 2026 — current repository checkpoint

- Main is at merge commit `496a0ff` from PR #22. The matching main-push workflow run #568 was cancelled; PR #22 run #565 passed on the PR head SHA, which is not a substitute for a completed run on the merge commit.
- Room is version 17. Migration 16→17 removes the unused `agent_edit_jobs` table while preserving the Agent memory and gallery records; the migration test explicitly covers those records.
- This update extracts the Local Agent's existing system prompt into shared, Android-independent `AgentSystemPrompt` logic and keeps `LocalAgentViewModel` delegating to it. The production orchestrator, runtime gateway and response parser remain the production path.
- No separate Local Agent benchmark implementation exists in the tracked source tree, so no benchmark result or warm-reset metric is claimed.
- Pull-request workflow runs now publish the existing universal and ARM64 debug APK artifacts with the same names and 14-day retention as main-push runs; verify the exact PR run before treating this change as accepted.
