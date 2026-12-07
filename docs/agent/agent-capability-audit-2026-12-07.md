# Aura Agent capability audit — 2026-12-07

## Executive result

The Aura Agent implementation has a structured local-assistant architecture with a bounded tool allowlist, LiteRT-backed conversation runtime, local model download/integrity checks, media-library action handlers, editing routes, imported-skill support, and explicit confirmation/privacy checks for sensitive operations. The code and unit-level contracts were tested, and the app was installed and launched on an Android 15 Pixel 9 emulator.

**A complete live-model or photo-edit end-to-end test was not possible in this emulator.** Its Android system reports 2.4 GB total RAM. Aura's Qwen3 0.6B policy requires at least 4,096 MB device RAM and a 256 MB app heap; the LaMa inpainting policy requires at least 3,072 MB and a 192 MB app heap. The app correctly displayed Qwen as unsupported and did not attempt model inference. Media access was also left off and the emulator had no user media. No user photos were accessed or modified, and no model was downloaded.

## Verification performed

| Check | Result | Notes |
|---|---|---|
| Debug unit tests | PASS — 297 tests, 0 failures, 0 errors, 0 skipped | Full suite after the intent-policy change; XML test reports counted |
| Focused continuation-save policy test | PASS | Includes positive requests, direct questions, tentative language, and negation |
| Android lint | PASS | `:app:lintDebug` passed when run independently with `--no-parallel` |
| Debug APK | PASS | `:app:assembleDebug` completed |
| Release APK | PASS | `:app:assembleRelease` completed; output is unsigned |
| Runtime launch | PASS | Installed and launched `ai.sakana.aura.gallery/.MainActivity` on Android 15 emulator |
| Agent panel | PASS | Opened the real Compose agent sheet and inspected its accessibility/UI tree |
| Qwen live inference | BLOCKED BY DEVICE POLICY | Emulator reports 2.4 GB; Qwen needs 4.0 GB and app heap >=256 MB |
| LaMa live inpainting | NOT RUN | LaMa device policy needs at least 3.0 GB and app heap >=192 MB; no real image/mask supplied |
| Gallery action end-to-end | NOT RUN | Media permission intentionally not granted; no gallery items available |

A combined Gradle invocation once hit an internal Android Lint `LintDriver` worker exception while analyzing test sources. Running `:app:lintDebug` separately and without parallel execution passed. The release build emitted R8 Kotlin-metadata compatibility warnings (R8 reports that some Kotlin metadata may be newer than its parser), but release packaging completed successfully. Kotlin also reports a pre-existing deprecated `ScrollableTabRow` call in `GenerationIntelligenceScreen.kt:109`; it did not fail lint or compilation.

## Implemented capability map

### Conversation and tool execution

- `LiteRtAgentConversationRuntime` owns the local LiteRT conversation session and streaming.
- `AgentConversationOrchestrator` builds bounded prompt context, parses structured JSON tool requests, and sanitizes tool results before continuing a turn.
- `AgentResponseParser` permits only named Aura operations, at most 4 actions per response, 8 arguments per action, bounded argument keys/values, and a 1,200-character user-visible message.
- Unknown tools such as `run_shell` are rejected. Generated code is not evaluated; the agent is not a general shell executor.
- The UI action dispatcher implements gallery navigation, metadata search, opening the latest photo/video, refresh, on-device analysis, exact/similar duplicate scans, tone-editor launch, AI Erase launch, continuation-shot suggestions and saving, trash/restore, settings, and privacy-filtered web-search requests.

### Media understanding and continuation shots

- The continuation grouper uses capture-time proximity, image aspect ratio, and perceptual-hash distance. It produces suggestions, not a semantic guarantee that images are the same scene or a true burst.
- Existing tests cover grouping similar adjacent shots and splitting groups when timing, shape, or visual similarity changes.
- Saving a suggested group persists a user-visible AI Set, so it is treated as a separate write action from generating suggestions.

### Editing and versions

- The tone editor is a separate non-destructive editing route; saving is intended to create a derivative rather than overwrite the selected source.
- `AiEraseProcessor` contains an ONNX Runtime LaMa path. It checks the mask and model file, processes a context crop at 512×512, and composites generated pixels only where the user's mask is visible. The processor returns a new bitmap copy of the original.
- AI Erase requests, masks, inpainting output rules, bridge client behavior, and version metadata have unit-test coverage. A successful unit test is not equivalent to a real model inference or a quality assessment of inpainted pixels.
- The UI describes OCR/text candidates as regions for user review; the user must inspect/confirm the erase mask and save a separate copy.

### Safety, privacy, and skills

- Trash requires explicit delete/trash/Recently Deleted intent and presents a confirmation path. Permanent deletion is not exposed as an agent tool.
- Restoration is routed only against the Recently Deleted collection.
- Web search rejects content URIs, local storage paths, media filenames, overlong queries, and values that match private gallery metadata. The app queues an eligible query for confirmation rather than opening a browser or sending it automatically.
- Imported skills are bounded untrusted references. The parser drops script/code payloads; skill content cannot add tools or override the agent's privileged rules.
- Media edits are constrained by source/destination version rules so an output cannot be the same URI as the source.

## Safety finding fixed during this audit

The original `save_continuation_set` UI handler relied on the model prompt to remember that users must explicitly ask to save a suggestion. Unlike trash, the handler itself did not independently verify the current user request before persisting an AI Set. A malformed or over-eager model response could therefore request a save after the user had only asked to find/show continuation groups.

The handler now calls `AgentActionPolicy.authorizeContinuationSave(originalPrompt)` before persistence. The policy fails closed unless the current turn uses a save/create/add/store/keep action, identifies the current group or set, and does not read as a negated, tentative, or advice-only statement. A regression test covers explicit commands and requests, negation, questions such as “Should I save this continuation group?”, and tentative language such as “Maybe save these shots for later”.

## Device/runtime evidence and remaining work

The app opened normally on the Android 15 emulator. The agent sheet showed:

- `Media access is off`
- `Private chat · Qwen3 0.6B`
- `614 MB · UNSUPPORTED`
- `Qwen3 0.6B requires at least 4.0 GB device RAM; this device reports 2.4 GB.`

This is the expected fail-closed device-policy behavior. Because the same emulator is below LaMa's 3 GB minimum, this run cannot establish actual local chat latency, tool selection quality, OCR performance, object-removal quality, or successful edited-image export/version persistence in a real device session.

The next meaningful runtime test needs an Android device whose reported memory and app heap pass Aura's model gates (Qwen: total RAM >= 4,096 MB and heap >=256 MB; LaMa: total RAM >=3,072 MB and heap >=192 MB), the models downloaded and SHA-256 verified, and a small set of disposable test photos. The complete manual flow should then cover a harmless search/navigation request, continuation suggestions without saving, an explicit save, a negated save request, AI Erase preview/mask confirmation/export, and restore from Recently Deleted.
