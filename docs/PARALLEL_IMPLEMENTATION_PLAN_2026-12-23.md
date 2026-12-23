# Aura AI Gallery — Parallel Remediation Work Plan

**Prepared:** 23 December 2026  
**Integration branch:** `main` only  
**Baseline source:** `2519e61a77f90cac4f5a01c7e3f29ac965e5d798`  
**Baseline workflow:** Android verification #707 (`51220245484`); API 36 instrumentation was still running when this plan was prepared.

## Objective

Divide the remaining audit remediation into independently executable work packages so several agents can work at the same time without editing the same source files or racing Git history.

This is a work-allocation plan, not evidence that the listed fixes have already been implemented.

## Parallel execution rules

1. Every agent starts from the same baseline SHA in an isolated workspace or clone. Agents must not share a mutable checkout.
2. Agents must not create task branches, push directly to `main`, or independently rewrite the shared Git history.
3. Each agent owns only the files listed in its work package. Do not reformat, rename, or opportunistically edit files owned by another package.
4. Each agent returns a patch (or a commit object that the integrator can apply), a changed-file manifest, test output, and any unresolved questions. No secrets, provider tokens, signing keys, or personal data may be included.
5. One integration owner applies accepted patches sequentially to `main`, resolves cross-package seams, runs the required tests, then commits and pushes each accepted wave to `main`.
6. After every integration commit, record its exact SHA and matching GitHub Actions run. A pass on the baseline SHA does not verify a later commit.
7. If an agent discovers that a necessary change is outside its ownership, it must report the dependency instead of editing that file.

## Work package matrix

| ID | Parallel owner | Audit scope | Primary deliverable | Dependency |
|---|---|---|---|---|
| P1 | Provider security | AURA-01, AURA-02, AURA-03 | Safe token draft handling; downgrade-resistant video redirects; cancellation-safe image requests | None |
| P2 | Media publication | AURA-05, AURA-10 | Pending-row cleanup; stronger MP4 validation before publication | None; coordinate publisher callback contract with P3 |
| P3 | Durable operations | AURA-04 | Room v21 operation jobs, transactional DAO, Flow history, crash recovery and output-URI reconciliation | None; publish the v21 entity/DAO/callback contract early |
| P4 | Backup compatibility | AURA-06 | Version-aware v18/v19/v20 backup restore into the current schema with authenticated, rollback-safe restore | Must consume P3's agreed v21 schema/migration contract; do not edit the Room database or schema export |
| P5 | CI and provider tests | AURA-08 | Wire existing contract guards into main CI; add PR added-line Compose resource guard; close test-execution gaps | P1/P2 test interfaces; no edits to provider production files |
| P6 | Docs and localization | AURA-07, AURA-09 | Reconcile active docs after implementation SHA is known; shrink localization hardcoded-string baseline and cover key workflows | Final integration SHAs/schema version; coordinate exact status wording with integrator |
| P7 | Release acceptance and supply chain | AURA-11, AURA-12 | Repeatable device/provider acceptance evidence; dependency/SBOM/license/security workflow proposal and safe CI gates | CI integration from P5; physical-device/provider access may remain external gates |

## P1 — Provider credential and transport security

**Own these files:**
- `app/src/main/java/ai/sakana/aura/gallery/presentation/ImageStudioScreen.kt`
- `app/src/main/java/ai/sakana/aura/gallery/data/provider/HuggingFaceImageClient.kt`
- `app/src/main/java/ai/sakana/aura/gallery/data/provider/HuggingFaceVideoClient.kt`
- New or existing tests dedicated to the two Hugging Face clients and token-state behavior.

**Implement:**
- Change only the token draft to process-local Compose `remember`; preserve saveable state for non-secret UI fields.
- Keep clearing the token after every save attempt and on dismissal/navigation.
- Reject HTTPS-to-HTTP redirects for generated-media downloads; explicitly validate redirect host policy, response status, redirect bounds, and temporary-file cleanup.
- Replace direct continuation `resume` / `resumeWithException` callbacks in the image client with the project's cancellation-safe `executeCancellable` bridge.
- Preserve existing request validation, response bounds, response-body closure and provider error semantics.

**Acceptance:**
- Token value is absent from saved-instance-state after rotation/recreation; process recreation and navigation do not restore it.
- HTTPS-to-HTTPS allowed; HTTPS-to-HTTP rejected; unexpected CDN host policy is explicit; redirect loops fail safely.
- Cancellation before/during callback does not cause a second-resume exception and cancels the OkHttp call.
- Response bodies close on every terminal path; temporary files are deleted on rejected responses.

**Do not edit:** Room, operation store, MediaStore publisher, CI workflow or documentation.

## P2 — Media publication and MP4 integrity

**Own these files:**
- `app/src/main/java/ai/sakana/aura/gallery/data/provider/MediaStoreVideoPublisher.kt`
- The current `GeneratedVideoRules` implementation (currently in `HuggingFaceVideoClient.kt`; coordinate its extraction/ownership with P1 before moving it).
- Dedicated publisher and MP4 validation tests.

**Implement:**
- Put `onCreated(uri)` inside the publisher's cleanup `try` scope.
- Preserve the distinction between pending and published MediaStore states.
- Validate MP4 structure beyond a four-byte `ftyp` signature: inspect a real video track, dimensions and positive duration using Android media APIs; decode a representative frame where supported.
- Keep size limits and delete invalid temporary output before any MediaStore publication.
- Keep cancellation cleanup safe and do not delete a successfully published user-visible output during later history reconciliation.

**Acceptance:**
- A throwing `onCreated` callback removes the pending row.
- Valid MP4 passes; header-only, truncated, no-video-track, invalid-dimension, zero-duration and unreadable-frame fixtures fail.
- All failure paths clean temporary output and app-created pending rows; source media is never removed.

**Coordination:** P3 owns operation-job persistence and recovery. P2 owns publisher internals. Agree on the `onCreated` / `onPublished` callback semantics; do not change P3's call sites without an explicit interface note.

## P3 — Room v21 durable operation history

**Own these files:**
- `app/src/main/java/ai/sakana/aura/gallery/data/local/AuraGalleryDatabase.kt`
- New operation-job Room entity and DAO files under the existing local database package.
- `app/src/main/java/ai/sakana/aura/gallery/data/operation/OperationJobStore.kt`
- `app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/21.json`
- Operation call sites and tests needed to persist source, pending-output and published-output URIs.

**Implement:**
- Add `operation_jobs` with operation type, status, timestamps, progress, source URI, pending output URI, published output URI, message and error.
- Add and register explicit v20 → v21 migration; retain all previous migration paths and schema exports.
- Replace SharedPreferences JSON persistence with transactional DAO writes and Room Flow.
- Persist a job before network processing or MediaStore insertion.
- Mark nonterminal jobs interrupted on startup; never replay them.
- Make terminal transitions idempotent.
- Persist pending/published output URIs at their actual publisher boundaries.
- Reconcile only confirmed app-created pending rows belonging to interrupted jobs; preserve published outputs and all source/user media.
- Share the entity/DAO and publisher callback contract with P4 and P2 early, without asking those agents to edit Room files.

**Acceptance:**
- Migration tests cover v20 → v21 and all supported prior migration paths.
- Process-death tests cover after job creation, during upload/processing, after MediaStore insertion, before publication, and after publication but before terminal job state.
- Repeated callbacks cannot mutate terminal records.
- Flow observers see committed state; no `SharedPreferences.apply()` persistence remains for operation jobs.

## P4 — Encrypted backup compatibility

**Own these files:**
- `app/src/main/java/ai/sakana/aura/gallery/data/backup/EncryptedRoomBackupManager.kt`
- New backup migration/compatibility helper files.
- Dedicated backup compatibility and rollback tests/fixtures.

**Implement:**
- Support v18, v19 and v20 backups restoring into the integrated current schema (expected v21 after P3).
- Preserve AES-GCM authentication, stream bounds, descriptor validation, foreign-key checks and rollback semantics.
- Use a safe version-aware migration design; do not simply ignore the identity hash, copy old rows into the live DB without migration, or weaken authentication.
- Authenticate the entire encrypted stream before committing the restore transaction.
- Reject unsupported future versions and malformed backup descriptors.

**Acceptance:**
- Valid v18/v19/v20 fixtures restore into the agreed current schema.
- Wrong password, modified ciphertext, unknown table/column, duplicate descriptors, oversized fields and FK violations leave the existing live database unchanged.
- Original MediaStore files are never changed or deleted.

**Dependency:** P3 must publish the exact v21 schema/migration contract before P4's final integration. P4 may build its isolated helper/tests in parallel, but must not modify `AuraGalleryDatabase.kt` or Room schema exports.

## P5 — CI enforcement and provider test infrastructure

**Own these files:**
- `.github/workflows/android.yml`
- New or existing Python contract guard tests under `tools/`.
- Test-only HTTP fixture/infrastructure files that do not overlap P1 production sources or its test files.

**Implement:**
- Run `tools/test_compose_string_resources.py`, `tools/test_workflow_action_pins.py` and `tools/test_database_sql_escaping.py` in the main Android verification workflow.
- Run the added-line Compose resource guard on pull requests using the PR base/head SHAs.
- Ensure Python tests fail CI on nonzero exit and are independent of local-only state.
- Coordinate MockWebServer/transport fixtures with P1; P5 owns CI wiring and shared test infrastructure only, not provider production classes.

**Acceptance:**
- Deliberately broken fixtures fail CI; clean fixtures pass.
- Workflow action pins are validated for all third-party actions.
- SQL escaping and added Compose string guard are enforced by main CI.
- CI reports a useful failing test name and does not hide failures behind pipelines.

## P6 — Documentation and localization

**Own these files:**
- `README.md`
- `ROADMAP.md`
- `docs/PROJECT_PLAN.md`
- `docs/LOCAL_AGENT.md`
- Relevant active implementation/status guides and localization resource files.
- Localization guard/baseline files, coordinated with P5 if CI wiring is needed.

**Implement:**
- Reconcile Room version, entity count, migration descriptions, source SHA, CI run links, current build artifacts and still-open acceptance gates after implementation is merged.
- Distinguish historical reports from current source status; do not rewrite historical run records as current evidence.
- Extract hardcoded strings by workflow, starting with Settings, Image Studio, Video Studio, AI Erase, errors, consent/approval dialogs and accessibility descriptions.
- Keep English/Japanese resource keys aligned, add pseudo-localization/layout checks, and make any hardcoded-string baseline shrink-only.

**Acceptance:**
- No active document claims Room v18/v20 as current after v21 lands.
- All current-status claims reference a concrete source SHA and its own workflow run.
- Historical evidence remains dated and labelled.
- Resource key parity and localization checks pass; baseline does not grow.

**Dependency:** Documentation must not publish a future schema version or claim acceptance before the corresponding source commit and CI evidence exist.

## P7 — Physical-device acceptance and supply chain

**Own these files:**
- New benchmark/acceptance scripts and reports under `tools/` and `docs/`.
- Dedicated dependency review, SBOM and license-policy workflow/configuration files.
- Do not modify application production source unless the integrator reassigns a narrowly scoped finding.

**Implement:**
- Make the three-warmed-pass, 1,000+ media item physical-device benchmark repeatable and attach raw evidence.
- Define low-memory, permission, accessibility, Agent inference, live Hugging Face, live Colab and ONNX network-capture acceptance procedures.
- Add dependency review, SBOM generation and license allowlisting with explicit exceptions and reproducible output; do not assert CVEs without a real scan.
- Keep signed release verification separate from unsigned debug build success.

**Acceptance:**
- Physical-device results include device/API/build SHA, warm-up, sample count, frame-time distribution and memory/thermal context.
- Live-provider records are sanitized and clearly separated from CI fixture tests.
- SBOM and license reports are generated and reviewed; new unapproved licenses or critical policy violations fail the relevant gate.
- Signed APK/AAB verification is demonstrated with authorized release credentials; never commit signing material.

## Integration order

Parallel development may begin for P1, P2, P3, P5 and P7. P4 may prepare its compatibility helper and fixtures while waiting for P3's schema contract. P6 can inventory stale claims and extract strings, but must finalize current-status values after integration.

The integration owner lands changes in this order:

1. P1 and P2 (independent security/media fixes).
2. P3 (Room v21 and operation recovery).
3. P4 (backup compatibility against the final v21 schema).
4. P5 (CI enforcement and full regression suite).
5. P6 (documentation and localization status reconciliation).
6. P7 (remaining acceptance evidence and release gates).

After each integrated package: run focused tests, `:app:check`, `:app:testDebugUnitTest`, `:app:lint`, relevant connected instrumentation, `:app:verifyRoborazziDebug`, debug packaging and minified release contract checks as appropriate. Run the full workflow on the exact final SHA.

## Agent handoff template

Every agent returns:

- Work package ID and baseline SHA.
- Exact changed-file list.
- Summary of implementation and design decisions.
- Tests run with exact commands and exit codes.
- Test files/fixtures added.
- Any unverified behavior or external acceptance still required.
- Patch bundle or commit SHA for the integrator.
- Confirmation that no unowned files, secrets or unrelated formatting changes are included.

## Global definition of done

A work package is done only when its owned files are implemented, focused regression tests pass, the patch applies cleanly to the agreed integration base, no overlapping file ownership was violated, and the integrator has verified it in the full repository.

A project release is not ready until security and data-recovery waves are green, exact-SHA CI is complete (including API 36 instrumentation), and physical-device, live-provider, performance, accessibility and signed-release acceptance gates are explicitly closed or formally deferred.
