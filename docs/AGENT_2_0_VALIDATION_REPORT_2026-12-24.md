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

## Remaining Release 1 work

- Resolve any Android CI compile, unit-test or lint findings and repush fixes to main.
- Confirm Room instrumentation/migration checks on the exact commit.
- Validate on a physical device, including remote upload approval expiry/change rejection, process-death handling, editor handoff and plan progress.
- Keep the deferred product scope out of this release: specialist LLMs, parallel agents, new image/video capabilities, semantic visual search, Storytelling, provider-manager UI, new runtimes and Room v22 remain separate proposals.

The immediate Release 1 code path is now implemented in source, but it is not release-verified until those checks pass.
