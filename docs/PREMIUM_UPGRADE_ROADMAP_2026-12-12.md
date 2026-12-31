# Aura AI Gallery — Premium Upgrade Execution Plan

**Source brief:** aura-ai-gallery-premium-upgrade.html  
**Implementation baseline reviewed:** main at 2eddfcdc11f740cb083319edd2bf97cd4af8f2ec
**Execution policy:** direct commits to main; no task branches  
**Last revalidated:** 13 December 2026

This plan reconciles the premium-upgrade audit with docs/BUILD_COMPLETION_GUIDE_2026-12-11.md. The premium brief changes the order: establish release truth, automated visual protection, and localization/accessibility safeguards before the major Agent UI refactor.

## 31 December 2026 — current-main reconciliation addendum

The original premium brief and its 13 December revalidation are historical. The latest Android source checkpoint is [b9ca725](https://github.com/samredwings/Aura-AI-Gallery/commit/b9ca725705dcc96e96ab975a01315f1116f0262f); Android run #1019 passed on that exact source. Responsive bottom-bar/rail navigation is a later product decision and supersedes the original remove-bottom-bar direction. The full finding-by-finding reconciliation is [RE_AUDIT_2026-12-31.md](audits/RE_AUDIT_2026-12-31.md).

- Viewer zoom, reviewed Agent attachments, Room edit-job persistence, custom albums and attachment/result cards now exist. Full editing/preview/commit without leaving Agent remains incomplete because editor screens still hand off to dedicated screens.
- The 37 checklist boxes (22 checked, 15 unchecked) remain the historical 13 December ledger, not a current completion percentage. Keep the S1 exit criterion open.
- Theme/accessibility/localization remain partial: no light color scheme is wired; touch targets, TalkBack, keyboard and reduced-motion checks are not app-wide; remaining Compose copy and native Japanese review remain open.
- Paging 3 and 1,000+ media physical-device performance remain open. Bounded thumbnails do not close large-library acceptance.
- Roborazzi exists, but six canonical screens across dark/light modes and four density configurations are not covered.
- The signed APK/AAB workflow exists, but no release tag or GitHub Release exists. Signing and install/update acceptance remain open.
- NCNN has runtime/model-delivery foundations, but its model catalog is intentionally empty. No NCNN model feature is enabled.
- Direct-main workflow gaps were fixed: Compose string-diff validation and supply-chain delta comparison now run on main pushes. Runs #1023 and #311 were in progress when this audit was recorded.

## Historical checklist status — 13 December baseline

The checklist below preserves the original execution ledger. It is not a recalculated current-main percentage; use this 31 December addendum and the current re-audit above it.

## Current progress

### S0 — Release truth and safety net

- [x] Derive versionName from a validated vMAJOR.MINOR.PATCH Git tag; retain run-number naming for CI builds and 0.1.0-dev for local builds.
- [x] Add a regression script proving tag, branch-build, and malformed-tag behavior. The original configuration failed the v1.2.3 assertion; the corrected configuration passes.
- [x] Add Roborazzi 1.79.0 + Robolectric 4.18.1 Compose screenshot infrastructure.
- [x] Record and verify the first 360dp dark design-system screenshot golden.
- [x] Add automated 4.5:1 contrast checks for PaperFaint on Void, Surface2 and Surface3; update the token to #8F8D87.
- [x] Raise the smallest token-driven metadata style to 12sp.
- [x] Add Android CI verification for tag-version policy and screenshot comparison.
- [x] Build both release APK and AAB locally; validate the AAB with pinned Bundletool 1.18.2 and its verified SHA-256.
- [x] Update tag-release workflow to produce a signed APK and AAB, validate both signatures/bundle structure, and publish the R8 mapping, release metadata and SHA-256 manifest.
- [x] Make the tag workflow require the tag to equal the current main commit and rerun source, unit, lint and visual regression gates on that exact tagged source before signing/publishing.
- [ ] Expand visual coverage to the six canonical Library, Viewer, Agent, Albums, Settings and Result surfaces across dark/light themes and four density configurations.
- [x] Add locale configuration and Japanese resources; localize the current navigation labels and Agent accessibility actions; enforce a tested string-resource guard in both Android CI and tag-release verification.
- [ ] Extract the remaining existing user-facing Compose copy screen-by-screen; add native Japanese copy review before claiming localization complete.
- [ ] Execute the signed tag workflow with the protected release secrets. A local AAB validation without signing secrets is not a signed distribution artifact.
- [x] Confirmed the first fully green Android workflow run for the S0 implementation commit: run #418 passed on 53e7f141.

S0 evidence from the implementation workspace: :app:check, debug and release JVM tests, lint, and :app:verifyRoborazziDebug passed together. tools/test-release-version.sh passed. :app:assembleRelease :app:bundleRelease produced the APK and AAB; Bundletool 1.18.2 validated the AAB. A second build used a disposable local PKCS12 certificate and passed apksigner, jarsigner and Bundletool checks; that certificate and its artifacts are verification-only and are not distribution credentials. The protected GitHub signing secrets are still required for a real release.

### S1 — Agent-first product shell

- [x] Remove the persistent AuraBottomBar; Photos, Albums and Explore remain reachable from the overflow navigation sheet on their primary screens, and secondary destinations are listed in the same sheet.
- [x] Replace the expandable FAB with one direct floating Aura Agent orb. The click path carries the current selected-media context into the Agent; secondary actions remain in their relevant destination screens rather than a competing orb menu.
- [x] Add a multi-photo picker limited to nine reviewed attachments, thumbnail strip, and removal controls.
- [x] Create a Room-backed edit-job lifecycle (Request → Plan → Preview → Review → Commit) with cancellation and explicit approval before any external upload. Room v19 persists every stage and refuses commit until a result reaches PREVIEW_READY.
- [x] Route AI Erase, tone adjustments and supported edit engines through the shared Agent lifecycle without removing existing LaMa, Colab, export, version-history or credential protections.
- [x] Add inline attachment and result cards, before/after review, re-prompt/retry, discard, save-as-new-version and share actions.

**Exit:** a user can select and attach photo(s), ask Aura to edit conversationally, approve the plan, preview and review the result, retry or discard it, then commit a separate version and share it without leaving the Agent conversation. This remains open until Agent chat exposes durable result/retry/share cards and users can complete these actions without leaving the conversation.

### S2 — Premium visual feel and accessibility

- [x] Fix the measured faint-text contrast and 12sp metadata floor.
- [ ] Finish a fully mode-aware theme system. Palette/typography are centralized in AuraDesignSystem; shared shape, elevation and motion tokens are now defined and MaterialTheme uses the shared shapes. Semantic-color migration and light-mode token conversion remain open.
- [ ] Add a light theme and ensure screenshots cover both theme modes.
- [ ] Apply 48dp interactive targets, clear TalkBack labels, keyboard focus and reduced-motion behavior.
- [ ] Add AuraScaffold, AuraTopBar, AuraEmptyState, AuraPermissionGate and AuraErrorSurface where they reduce actual duplication.
- [ ] Apply splash, edge-to-edge and system-bar appearance consistently.

### S3 — Scale and media performance

The 13 December 1,001-item API 35 emulator run failed the 95%-within-16-ms target (0% of 2,146 sampled frames); cold start and initial MediaStore scan also exceeded their recorded limits. This is emulator-only evidence and does not replace three warm physical-device runs. See [the detailed measurement](performance/scrolling-1000-items-2026-12-13.md). Video thumbnail decoding is bounded to two concurrent native decoders and 24 MiB of cached bitmap allocations; this is a targeted memory/concurrency safeguard, not evidence that the 1,000-item scroll target is met.

- [ ] Move large MediaStore collections to a Room-backed Paging 3 presentation pipeline and reconcile refreshes without duplicating originals.
- [x] Bound thumbnail loading/caching: photo tiles use Coil AsyncImage; video tiles use a 24 MiB byte-bounded LRU bitmap cache and a two-permit native decode gate. LRU eviction and concurrency limits have Android/JVM coverage. Paging 3 remains a separate open item.
- [ ] Add Baseline Profiles and JankStats/benchmark instrumentation.
- [ ] Measure memory pressure, concurrent local model residency and cancellation behavior on real device classes.
- [ ] Preserve the existing 1,000+ media physical-device acceptance target (at least 95% of sampled frames within 16ms over three warm runs); use 20,000 items as a scale test target, not a claim about current results.

### S4 — Store and privacy release

- [x] Add Room-backed custom album metadata and membership (create, rename, delete, add/remove; reference MediaStore originals rather than copying assets). Room v20 stores custom album records and `content://` membership references; Albums supports create, rename, delete and membership editing. Partial-photo grants preserve hidden membership entries; deleting an album removes only its membership rows, never source media.
- [ ] Consolidate provider status and Auto / On-device only / Online only policy with explicit per-operation cloud approval. Do not show LocalDream as available until its real adapter and model lifecycle exist.
- [ ] Add locale selection/resources, app data-safety declarations, model-license/provenance audit and opt-in crash reporting.
- [x] Replace deprecated Security Crypto encrypted preferences with a Keystore-backed AES-GCM credential store; migrate securely and fail closed with no plaintext fallback. The Colab bridge and Hugging Face token stores now use independent Android Keystore keys, versioned AES-GCM envelopes, authenticated store/field context, atomic migration markers and retry/explicit-clear recovery; Android instrumentation tests cover migration, ciphertext privacy, tampering, field swapping and lost-key behavior.
- [ ] Complete device, permission, accessibility, thermal, privacy and signed-store acceptance.

**Explicit deferrals:** automatic fictional-character identity claims, NCNN model-facing features, cloud-backup/provider-transfer assumptions, video-generation extras, and broad tablet-specific redesign remain deferred until their dedicated quality, licensing and device criteria are met.

## Database migration sequencing

The premium source brief assigns both agent_edit_jobs and custom album tables to Room v15. That historical note is superseded by the live main-branch migration chain: Room v19 now contains the durable edit-job lifecycle, and custom album metadata/membership are added additively in **Room v20**. Do not rewrite historical migration snapshots. Export and commit the generated v20 schema, register `MIGRATION_19_20`, and retain upgrade tests that prove existing media survives while album deletion cascades only its membership rows.

## Non-negotiable product and safety invariants

- The original media item is immutable; successful edits are new derivatives and version-history records.
- No private photo is uploaded to Colab or another remote provider as a side effect of chatting. Cloud transfer requires operation-level user approval.
- Existing pending-action approval remains explicit, durable across process death and single-consumption.
- Imported generation metadata remains untrusted until confirmed; prompt text is not retained as raw provenance.
- Personal People identity and fictional-character matching remain separate systems. Visual similarity is candidate evidence, not proof of identity; automatic merging remains disabled.
- Never claim physical-device performance, model quality, interactive permissions, signing or Play distribution without corresponding reproducible evidence.

## Validation commands

    ./gradlew --no-daemon :app:check :app:testDebugUnitTest :app:lint :app:verifyRoborazziDebug
    bash tools/test-release-version.sh
    ./gradlew --no-daemon :app:assembleRelease :app:bundleRelease

The tag workflow additionally requires a current-main tag, protected signing secrets, signature checks, Bundletool validation, R8 mapping retention, release metadata and artifact checksums.

## Implementation history

- **23 December 2026 — Interrupted edit-job recovery:** Removed the invalid `INTERRUPTED → PROCESSING` transition. An interrupted job is now terminal for processing; retry creates a fresh edit job instead of replaying the previous operation. Added the interrupted stage to terminal-state unit coverage. All 85 Android 15 emulator instrumentation tests pass.

- **23 December 2026 — Room-backed custom albums:** Added Room v20 `custom_albums` and `custom_album_memberships` tables, generated schema snapshot and additive v19→v20 migration. The Albums screen now supports create, rename, delete and add/remove membership for custom albums. Membership is stored as validated `content://` references; source MediaStore items remain untouched, deletion cascades only membership rows, and entries hidden by partial-photo permission are retained when editing the visible selection. Added domain validation tests, Room repository instrumentation tests and a migration test. On Android 15 emulator, all three repository tests and the v19→v20 migration test passed. Full local `:app:check`, debug/release JVM tests, lint and Roborazzi verification passed. Also corrected existing compile errors in Agent preview lifecycle wiring and Settings resource/horizontal-scroll imports discovered during the first local build.

- **23 December 2026 — App language selection:** Added System default, English and Japanese selection to Settings. Android 13+ uses the platform per-app LocaleManager; earlier Android versions apply the saved locale before Activity creation. A policy test covers supported tags and safe fallback. This does not mark localization complete: remaining Compose copy still needs extraction and native Japanese review.

- **23 December 2026 — Shared design tokens and thumbnail evidence:** Centralized shared shape, elevation and motion tokens in AuraDesignSystem and wired shared Material shapes. Added a 48dp minimum interaction-size token and applied it to the Agent attachment control, with a unit assertion. Confirmed the existing gallery thumbnail path uses Coil for photos and a 24 MiB byte-bounded LRU plus two-slot native decode gate for videos; eviction and concurrency tests cover those safeguards. Light-mode conversion, full semantic-color migration, app-wide touch-target audit, Paging 3, and physical-device performance acceptance remain open.

- **23 December 2026 — Room-backed edit-job lifecycle integration:** Room v19 now persists Agent edit requests, proposed plans, attachment references, approval, editor-open, processing, preview-ready, commit, cancellation and failure states. Editor actions are linked by the persisted pending-action ID; approval is checked again before editor routing. AI Erase records its result as review-ready before save. Video Studio records explicit Cloud upload consent only after Apply is tapped, then persists processing and the saved new-version URI. Interrupted processing jobs are recovered as `INTERRUPTED`. Video Studio now holds the generated MP4 for full playback review before publishing; Save New Copy and Discard are explicit user choices. Agent messages now carry persistent attachment thumbnails and durable edit-job result cards with before/after thumbnails, Open, Share and Try Again actions. The S1 exit criterion (complete editing and commit without leaving Agent) remains open because the editing surfaces still open as dedicated screens.

- **23 December 2026 — Agent Video Studio entry point:** Added the allowlisted `open_video_editor` action across the native tool schema, response parser and system prompt. The current video selected in the viewer is now retained as Agent context; explicit “edit this video” requests route to that item, while “edit latest video” and “open Video Studio” use the newest accessible video. The app resolves only permission-filtered gallery items and only opens the editor; no upload or edit occurs until the user applies an operation inside Video Studio. The local chat model is explicitly told it cannot inspect video frames. Regression coverage was added for routing, prompt constraints and tool registration.

- **23 December 2026 — Multi-item Agent attachments:** The existing Room v18 `attachmentUrisJson` column is now connected to the Agent composer, message persistence and restoration. Users can attach up to nine accessible gallery photos/videos, remove them before sending, and retain their references with the message after restart. The model receives only bounded filenames/type/dimension/duration metadata, not media pixels; the UI and system prompt explicitly prohibit claims of visual inspection. No database migration was needed. Remaining S1 work (durable edit-job orchestration, inline preview/review and save/share controls) remains open.


- **12 December 2026 — S1 navigation foundation:** Removed the persistent bottom bar, replaced the expandable multi-action launcher with one direct Aura Agent button, exposed Photos/Albums/Explore and secondary destinations through the overflow sheet on primary screens, and preserved the destination that launched Agent for Back navigation. Added navigation-policy and Compose semantics regression tests. Local `:app:check`, `:app:testDebugUnitTest`, `:app:lint` and `:app:verifyRoborazziDebug` passed. The remainder of S1 (multi-photo attachments, Room edit-job lifecycle, shared Agent edit orchestration and inline result review) remains open.

- **12 December 2026 — S0 localization guard increment:** commit [317a1dac2e6e98df0b8df42984970825397a41be](https://github.com/samredwings/Aura-AI-Gallery/commit/317a1dac2e6e98df0b8df42984970825397a41be) adds the Android locale configuration, matching English/Japanese resource keys for the current navigation and Agent accessibility labels, and a CI diff guard that rejects newly added hard-coded Compose UI copy. Six Python regression tests cover literal detection, resource completeness and manifest locale registration. Local :app:check, :app:testDebugUnitTest, :app:lint and :app:verifyRoborazziDebug passed. The tag-release workflow also runs the same guard. Existing Japanese copy is a scaffold and still needs a native review; remaining screen copy extraction remains open. Remote run #413 exposed a duplicate checkout YAML key introduced while publishing the change; the duplicate was removed, the API-matrix checkout was given full history, and the current verification is pending on the latest main commit.

- **12 December 2026 — S0 increment committed:** commit [1647194c18fde179d93009f94a04aafe8f29cee0](https://github.com/samredwings/Aura-AI-Gallery/commit/1647194c18fde179d93009f94a04aafe8f29cee0) added the visual-test baseline, contrast policy/test, tag-derived versions, signed AAB release path and premium execution plan. Local checks passed for :app:check, debug/release JVM tests, lint, Roborazzi golden verification, tag-version regression, release APK/AAB generation, temporary-key signature verification and Bundletool validation. GitHub Actions status for this exact source commit is tracked separately; do not treat local verification as a substitute for the remote CI result.


- **12 December 2026 — CI workflow corrections:** commits [9760d9c](https://github.com/samredwings/Aura-AI-Gallery/commit/9760d9cd87bd256586da1770b04578167019a484) and [e4074ae](https://github.com/samredwings/Aura-AI-Gallery/commit/e4074aec5fc131800031a52373e70bc533343d76) corrected checkout history configuration after the initial workflow YAML duplicate-key failure. Commit [b5dca6f](https://github.com/samredwings/Aura-AI-Gallery/commit/b5dca6feb9bffd3729d4afb9fb8b308d10130eb3) added the localization guard to the signed tag-release verification chain. Latest Android run #417 is pending; no green CI claim is made until it completes.

## 12 December 2026 — video text tracking increment

- The live main branch already contains the Video Editor surface, Colab video endpoint, range selection, glyph brush, text removal/replacement, lighting correction, restore, enhancement, 2× upscale, cancellation and derivative export. This increment does not recreate that existing functionality.
- Added an anchor-frame timestamp to the reviewed glyph-mask request. The Colab bridge now propagates the mask both forward and backward through the selected range with dense Farneback optical flow, writes a per-frame mask, and runs SDXL inpainting against each affected frame. Text replacement is placed using each tracked frame's mask bounds.
- Tracking is optical-flow-assisted, not a learned object tracker. Fast cuts, occlusion, large perspective changes and motion blur can cause drift; users should choose a clear anchor frame within the selected range and review the exported result. The SDXL frame-by-frame inpainting is not a temporal video diffusion model, so subtle flicker remains possible.
- Lighting correction remains OpenCV CLAHE, not a learned AI relighting model. Restore/enhance use Real-ESRGAN when it loads, with conservative classical fallbacks where documented; 2× upscale remains gated on the optional model and frame-count limit. Do not market these fallbacks as neural AI enhancement.
- AI Erase network cancellation was already present on main (`executeCancellable` registers `invokeOnCancellation { call.cancel() }`, commit `c5f9d6c`); no duplicate cancellation code was added.
- Verification: Colab notebook JSON and Python AST checks passed; Android unit tests and lint passed. The first combined Gradle invocation was killed during dependency/model preparation, then the unit-test and lint tasks were rerun separately and passed. Colab GPU runtime execution and real moving-text sample-video quality checks remain outstanding.


## 13 December 2026 — reliability and product-state reconciliation

- Fixed the Compose launch-overlay crash and added a startup regression test.
- Made video keyframe indexing resumable beyond the first 100 videos and visible when a per-video skip or failure occurs.
- Retained non-persistable Photo Picker media in app-private storage, and converted private file URIs to FileProvider content URIs when sharing/opening externally.
- Corrected gallery refresh metrics to read the actual Room row count rather than an asynchronously updated StateFlow value.
- Revalidated that Optimize has an explicit duplicate-copy delete confirmation plus Android system approval for MediaStore URIs; direct Agent deletion stays blocked.
- Revalidated password-encrypted local Room database backup/restore. Original media files are not part of that backup. Cloud backup/provider sync remains intentionally deferred.
- The video editor surface supports remove/replace text, lighting correction, restore, enhance and 2× upscale. Text masks use optical-flow propagation and frame-wise inpainting; this is not temporal video diffusion, so tracking drift/flicker remain possible. Lighting currently uses OpenCV correction, not learned AI relighting.


## 14 December 2026 — Keystore credential migration

- Replaced runtime credential reads/writes for the Colab bridge URL/token and Hugging Face Image Studio token with a shared AES-256-GCM storage primitive backed by separate non-exportable Android Keystore keys. Each field uses a random 96-bit IV, a 128-bit authentication tag and additional authenticated data binding the application package, preferences store, field name and envelope version.
- Kept AndroidX Security Crypto only as a read-only compatibility bridge for existing installations. Migration reads the legacy encrypted preferences, commits replacement ciphertext and a completion marker in one synchronous transaction, and deletes the old file only after that commit. Failed migration blocks reads/writes and preserves the source; retry or an explicit user-requested clear is required. No plaintext fallback was added.
- Added Android instrumentation coverage for ciphertext-only persistence, round-trip decryption, GCM tampering, cross-field ciphertext substitution, Colab and Hugging Face legacy migration, interrupted migration retry, missing-key fail-closed behavior and explicit credential clearing. The focused Pixel 9 / Android 15 suite passed 10/10 tests. Full CI-equivalent checks and remote GitHub Actions are tracked by the implementation commit.
