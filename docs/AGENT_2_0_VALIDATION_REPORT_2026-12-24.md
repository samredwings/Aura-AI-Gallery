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

## Follow-up sequence

Implement typed tool contracts and a static Kotlin capability registry only after the existing 15-tool dispatcher/sanitizer/native and legacy paths have end-to-end regression coverage. Then add exact-effect upload consent (provider, source digest, mask/parameter digest, operation, byte ceiling and expiry). Only after those gates should ordered multi-action plans and per-step UI be expanded.
