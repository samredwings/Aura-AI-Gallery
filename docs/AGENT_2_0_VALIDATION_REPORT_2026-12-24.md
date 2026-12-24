# Aura Agent 2.0 proposal validation — 24 December 2026

## Verdict

The Boss-agent direction is viable only as a single local reasoning model over deterministic Kotlin orchestration. The earlier multi-specialist proposal is too broad and contains inaccurate claims about current execution. Release 1 is narrowed to the corrected execution proposal in `AGENT_2_0_MULTI_AGENT_EXECUTION_PROPOSAL_2026-12-24.md`.

## Source validation

The attached current-build pipeline report describes a 15-tool allowlist, disabled automatic tool calling, approval-gated pending actions, editor handoff (not conversational pixel editing), metadata-only media search, and operation recovery that marks unfinished work interrupted rather than replaying it.

The uploaded repository validation report identifies these implementation truths and corrections:

- Video Studio edits are remote Colab operations; do not characterize video editing as offline/deterministic.
- `AiProviderRoutingRules` is present but not integrated into actual provider execution; do not describe Offline-only/Auto/Remote-only as enforced runtime behavior.
- Fal is accessed through the Hugging Face router and credential, not an independent credential/provider plane.
- `OperationJobStore` is bounded history (finished rows are pruned); a future child-step table must account for parent retention/cascade behavior.
- `PARTIAL` is terminal in Kotlin but was omitted from three DAO status filters.
- `search_media` matches display name, bucket/folder, relative path and MIME type; it is not semantic or visual search.
- The dispatcher already exists; extracting it is not a new task.

## Contradictions resolved

The corrected proposal replaces the old 1,279-line draft in full. It removes the conflicting specialist rosters and superseded baseline assertions. It also defers semantic search, storytelling, additional image/video capabilities, provider-manager UI, new runtimes, general task graphs and Room v22 pending separate evidence and proposals.

## Implemented in this change

1. Added `PARTIAL` to the DAO's unfinished exclusion, pending-output cleanup inclusion, and terminal-history pruning inclusion.
2. Corrected the model-facing `search_media` description to file name, folder, path or MIME type.
3. Added JVM coverage asserting the published search description is metadata-only.
4. Added Room instrumentation coverage for PARTIAL terminal handling, pending-output retention, and pruning behavior.
5. Replaced the superseded proposal with the corrected Release 1 source of truth.

## Verification status and limitations

- `git diff --check`: passed.
- Android unit tests and lint: not run in this environment because the Gradle 8.13 wrapper distribution could not be downloaded (network connection timed out).
- Room instrumentation tests: added, not executed; require an Android test runtime/device.
- No physical-device, provider-live, performance, or signed-release verification is claimed.
- Exact-SHA CI must be checked after the resulting commit is pushed. Do not mark Release 1 complete until CI and the device/provider gates pass.

## Release 1 implementation update

The following implementation slices are now present in the source tree; they are not a claim that the full Agent 2.0 roadmap is complete.

1. **Capability registry and typed requests:** added one compiled registry for the existing 15 allowlisted tools. It records accepted/required arguments, local/editor/external execution class, risk, approval policy and postcondition. The tool argument policy derives its allowlist from this registry. Persisted/native string arguments are parsed into typed request variants before dispatch.
2. **Typed result contracts:** action results are parsed into typed Kotlin result variants for ordinary actions, metadata search, continuation suggestions and failures, then encoded into the unchanged JSON envelope. The legacy continuation and native ToolResponse sanitizer paths remain intact.
3. **Ordered plan execution:** the dispatcher persists step state (RUNNING, SUCCEEDED, FAILED, editor handoff, separate confirmation, skipped, interrupted) and stops after the first failure, editor handoff or external confirmation handoff. Later steps are recorded as not run. The model is not asked to invent a retry after a failed/handoff batch.
4. **Durable progress without Room v22:** parent operation step summaries are stored in the existing operation_jobs.error ledger using a V2 format with V1 decode compatibility. The Agent sheet displays plan-level progress and individual step statuses. Process-death recovery marks running steps interrupted and pending steps skipped; no step is replayed.
5. **Exact remote consent:** Colab upload grants bind operation ID, provider, SHA-256 of the actual source bytes, effect/parameter digest (including reviewed mask and auxiliary video inputs), maximum uploaded file bytes and a maximum 120-second expiry. Agent edit grants are persisted in the existing agent_edit_jobs.planJson, validated and consumed once as the job enters PROCESSING. Image and video editor flows prepare the grant only after the final upload payload and parameters are ready. Video file hashing runs on Dispatchers.IO.
6. **Opaque media references:** search_media and continuation results return random app-owned media_ref tokens only; raw content:// URIs are rejected by the model-facing result sanitizer. References are process-local, bounded to 256 entries, expire after 15 minutes, and resolve only when the token maps to an item in the current permission-filtered media snapshot. Exact-target open/edit/trash actions accept media_ref. Expired, fabricated, process-stale, or no-longer-accessible references fail closed and must be searched again.

Regression tests were added for registry/schema parity, typed request/result parsing, fail-fast and editor/confirmation handoffs, durable step-ledger recovery, consent digest/expiry/byte-ceiling checks, one-use persistence consumption, URI-free result envelopes, and permission-scoped opaque-reference resolution/expiry.

## Verification status and limitations

- git diff --check: passed before publishing.
- Local Gradle verification: attempted, but blocked in Gradle plugin/dependency resolution by an external HTTPS connection timeout. No local compile/test/lint pass is claimed.
- Android CI: must be checked on the exact pushed commit. Room instrumentation/device gates remain separate from JVM unit tests and lint.
- No physical-device latency/PSS/thermal, live-Colab, or signed-release verification is claimed.

## Release 1 exact-SHA verification — 24 December 2026

Android verification run [#883](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905567) passed on source checkpoint `a4e8d5d68541dbb7bf93e849dd3e0084bbc779e3`. All three jobs passed: the primary verification job and connected Android instrumentation on API 34 and API 36.

The primary job passed Kotlin compilation, lint and unit tests, Compose visual-baseline verification, universal and ARM64 debug APK packaging, minified release APK and AAB builds, release/R8 contract checks, generated-version validation, Room schema checks (v7, v15, v18, v19, v20 and v21), Room migration instrumentation, and APK archive/signature/alignment/ABI checks. Both API 34 and API 36 instrumentation jobs completed successfully.

Supply-chain run [#173](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905243) also passed its dependency inventory and scan job. Its introduced-dependency review job was skipped; this report does not interpret that skipped job as an independent review approval.

CI uploaded universal and ARM64 **debug** APK artifacts. These are debug-key builds and are not established as update-compatible with an APK installed using a different signing key. The minified release APK/AAB were build- and contract-verified in CI; this is not a signed store release or proof that the protected production signing key was used.

## Remaining Release 1 acceptance work

- Physical-device acceptance: interactive permission grants/revocation, real-device memory/latency/thermal measurements, process-death behavior, plan progress, editor handoff, and rejection of changed/expired remote-consent payloads.
- Live-provider acceptance: execute the consent-bound Colab path and verify upload, failure, cancellation and result-import behavior against a real configured service. Do not infer this from emulator tests.
- Signed-release acceptance: verify the actual production signing configuration and install/update compatibility with the previously distributed app. No production signing key or signed store-ready APK is claimed here.

The CI compile, lint, unit, schema/migration and emulator instrumentation gates are now green for the source checkpoint above. Physical-device, live-provider and production-signing gates remain open. Deferred scope remains separate: specialist LLMs, parallel agents, new image/video capabilities, semantic visual search, Storytelling, provider-manager UI, new runtimes and Room v22.


## Final exact-main CI verification — 24 December 2026

This section supersedes the earlier “CI pending / Android tests not run” statements above. Those statements describe the earlier audit checkpoint, not the current source.

**Verified source SHA:** `a4e8d5d68541dbb7bf93e849dd3e0084bbc779e3`  
**Source commit:** [test(agent): align fixtures with opaque media refs](https://github.com/samredwings/Aura-AI-Gallery/commit/a4e8d5d68541dbb7bf93e849dd3e0084bbc779e3)

- **Android verification:** [run #883](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905567) — passed.
- **Supply-chain verification:** [run #173](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905243) — passed.
- The Android verify job passed `:app:check`, debug/release unit tests, lint, Compose/Robo­razzi visual-baseline verification, debug packaging, minified release APK/AAB build and verification, generated version validation, Room schema v21 checks and Room migration instrumentation.
- Android emulator instrumentation passed on **API 34** and **API 36**. These are emulator results, not physical-handset acceptance.
- The opaque media-reference change is included: model-facing search and continuation results use `media_ref` tokens rather than raw `content://` URIs. The updated contract fixtures and associated parser/sanitizer tests passed in this exact-main verification.

### Build artifacts from run #883

| Artifact | Size | Download |
|---|---:|---|
| Universal debug APK archive | 175,295,219 bytes | [GitHub artifact](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905567/artifacts/17741060665) |
| ARM64 debug APK archive | 89,658,365 bytes | [GitHub artifact](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905567/artifacts/17740224378) |
| Room schema v21 archive | 4,874 bytes | [GitHub artifact](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905567/artifacts/17739829872) |

The recorded SHA-256 values below are for the uploaded **artifact ZIP archives**, not standalone APK files:

- Universal debug archive: `e7dba6ca39787491af18679c5d9b64b15e26bcdcc948a895c051254b9c069800`
- ARM64 debug archive: `0ef3d4ec1b28abf1d90af74f5f32fb24a8b68718e778997b4c78560ea81539c1`

The workflow verified the minified release APK and Android App Bundle, but it did not publish them as downloadable artifacts in this run. The two downloadable packages above are **debug** builds. No claim is made that they use the user's previously installed APK's signing identity.

### Remaining acceptance gates

1. **Physical handset:** not verified. The Android API 34/36 jobs are emulators. The ATL sandbox could not be started in this session because the account had no compute credit; therefore no connected physical device or real-device interaction result is claimed.
2. **Live provider flows:** Colab upload/processing and Hugging Face/Fal generation still need a credentialed end-to-end smoke test. Contract tests are not a live-provider test.
3. **Installed-app upgrade/signature:** the previously installed APK's signing certificate/keystore has not been matched against these debug artifacts. A store-ready signed upgrade test remains open.
4. **Aggregate dependency findings:** the latest OSV scan completed and uploaded evidence, but a green scan job is not a zero-vulnerability claim. The normalized aggregate SBOM reported 84 package/version records. The repository's supply-chain baseline documents these as aggregate configuration findings (not proof that every record ships in or is reachable from the release APK); the CRITICAL/HIGH baseline needs ongoing dependency-configuration triage and new PR-introduced CRITICAL/HIGH findings remain policy-blocking.

### Release 1 conclusion

The Release 1 **source implementation and exact-main Android CI gates are verified** on the SHA above. Release 1 is not yet handset/provider/release-signature accepted. The Boss model is still one local Qwen planner over deterministic Kotlin orchestration: specialist sub-agent LLMs, parallel-agent execution and the deferred feature list remain out of this release.
