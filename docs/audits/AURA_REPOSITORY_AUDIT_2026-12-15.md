# Aura AI Gallery — repository audit
Audit date: 15 December 2026
Repository: samredwings/Aura-AI-Gallery
Branch audited: main
Baseline: b38d482bea52dff00b2e798d9982c97e0b819ab6

## Executive summary

The Android repository is structured and its baseline CI is green, but several requested user workflows have implementation gaps that are not covered by automated tests. This audit separates source-confirmed defects from device/GPU acceptance work that cannot be proved from repository inspection.

Baseline GitHub Actions run 49351831269 passed the verify job and Android API 34 and API 36 instrumentation jobs. This does not verify live Colab inference, physical-device editing lifecycle, or identity accuracy against a labelled personal photo library.

## Findings

### 1. Google Colab connectivity

Implemented:
- Android uses an HTTPS-only bridge with a bearer-token health handshake.
- Colab URL/token are stored using encrypted Android storage.
- Health checks are lifecycle-aware and periodically refreshed.
- Requests are cancellable; image and mask uploads and returned image sizes are bounded.
- HTTP/SSL redirects are disabled.
- The Colab notebook starts an authenticated FastAPI endpoint behind a temporary Cloudflare quick tunnel and loads SDXL inpainting lazily.
- Unit tests cover endpoint validation, authentication errors, server errors, cancellation, multipart upload and malformed responses.

Open risk:
- No CI job starts a real Colab GPU runtime and completes an actual edit.
- A healthy /health response does not prove that the SDXL checkpoint can load, CUDA inference succeeds, or the output can be returned and saved.
- Colab runtime restarts invalidate the old temporary tunnel URL and session token. Aura must be updated with the fresh values.
- Cold model initialization can fail or take materially longer than a warm health check.

Required acceptance:
1. Start a fresh Colab GPU runtime and run notebook setup/server cells.
2. Enter the current HTTPS tunnel URL and token into Aura and confirm health.
3. Complete one small-mask and one normal-size inpainting request.
4. Restart Colab, verify old credentials become unavailable, then reconnect with the new URL/token.
5. Interrupt network access during inference and verify errors/cancellation leave the editor usable.

Conclusion: bridge implementation and transport unit coverage exist; live GPU/tunnel acceptance remains open.

### 2. People and face scan

Implemented:
- ML Kit performs local face detection.
- Five-point facial landmarks align eligible face crops to 112 by 112 input for SFace.
- SFace ONNX embeddings run locally and are stored separately from face detections.
- Faces below 48 pixels on either box edge are not embedded.
- Suggested repeated-person groups use LSH candidate discovery and a cosine threshold of 0.45, with model/version and media-item constraints.
- People groups are suggestions; the user can review and save them and later rename, merge, split or remove saved groups.

Problems and limits:
- The 0.45 cosine threshold is an engineering default, not calibrated against Aura users' libraries.
- Requiring all five landmarks can exclude profile, occluded, blurry or low-light faces even when the detector finds a box.
- The 48-pixel cutoff excludes distant/small faces from identity embedding.
- Unit tests cover algorithmic geometry and clustering behavior, not real-world identity precision/recall.
- No checked-in labelled evaluation establishes false-merge or false-split rates across pose, lighting, skin tone, age, camera quality or group photos.
- An upstream SFace benchmark is not an Aura product accuracy measurement.

Required acceptance:
- Build an opt-in, locally stored labelled evaluation library.
- Measure precision, recall, false merges and false splits by face size, pose, lighting and group-photo conditions.
- Report detector hits, successfully embedded faces, too-small skips, missing-landmark skips and inference failures.
- Keep identity assignment user-reviewed and corrections reversible.

Conclusion: on-device detection and embeddings are implemented; person-matching quality is not product-validated.

### 3. Image crop tool

Confirmed limitation:
- The current editor exposes Original, 1:1, 4:3 and 16:9 crop ratios plus 90-degree rotation.
- Export and preview use a centered crop rectangle.
- No drag-to-reposition, edge/corner resize, or arbitrary crop rectangle is exposed.

Impact:
Users cannot reposition the crop to keep an off-centre face or subject. The current bright overlay describes the centered export region accurately, but this is a preset centered crop rather than an interactive crop tool.

Recommended implementation:
- Store normalized left, top, right and bottom crop bounds.
- Add pointer drag and resize handles, clamped to the rotated source image.
- Use the same normalized bounds in the preview and export paths.
- Preserve aspect-ratio presets as constraints and support reset.
- Add tests for portrait/landscape dimensions, 90/180/270-degree rotation, edge clamps and preview/export parity.

Conclusion: centered crop works; interactive positioning is a feature gap and remains unimplemented in this audit.

### 4. Re-edit after saving an edited image

Source trace:
- Viewer Edit opens the editor for the active media.
- Editor Save writes a separate derivative; it does not overwrite the original.
- Export inserts a media-version row, updates edit history and refreshes the MediaStore/Room gallery state.
- The success callback clears the editor route and opens the newly saved derivative in the viewer.
- Export-operation gate release is in a finally block.

Assessment:
I did not find a deterministic source-level condition that blocks opening the derivative in the editor again. The intended flow permits Viewer → Edit → Save → Viewer → Edit. The user's restart-only symptom is not explained by this source trace and must not be marked fixed on inspection alone.

Required reproduction:
- On the affected handset, open one photo, edit and save.
- Immediately tap Edit on the saved derivative, make a second change and save again without killing the process.
- Capture Logcat and the diagnostics report if the second navigation or save fails.
- Record the active URI, editor/viewer route transitions, export progress, export-gate state and exception stack.

Conclusion: suspected lifecycle defect remains unresolved pending a physical-device reproduction.

### 5. LiteRT local model loading

Confirmed defect:
- The full Aura Agent screen distinguishes a downloaded model that needs loading from a model that is not downloaded.
- The editor Aura Chat panel previously showed Download whenever the model was not ready and always called the download action.
- This omitted the Load path for an already-installed model and did not reflect queued/downloading status correctly.

Change included in this audit:
- The editor chat now uses a shared status policy: Load for an installed model, Download for a missing model, Retry for failed/cancelled download, and no action while loading/downloading or unsupported.
- The editor receives the existing ViewModel load action rather than queueing another model download.
- Unit tests cover downloaded, custom, missing, failed, active and unsupported states.

Required acceptance:
- Test cold loading from an installed file, idle unload/reload, custom model selection, low-memory refusal, download retry and opening editor chat after the full Agent has loaded or unloaded the model.

Conclusion: editor model action wiring defect addressed in source; handset acceptance remains required.

### 6. LiteRT token and context management

Confirmed design gap:
- Runtime is configured with a 2,048-token KV-cache limit.
- Before this audit, no live token count was read and no rolling conversation-compaction policy existed.
- Independent prompt caps permitted up to 6,000 characters of skill references, 1,800 characters of memory references and 16,000 characters of serialized tool results, in addition to system and user prompts.
- Recovery rebuilt the session and resent the same prompt. This does not fix an oversized prompt or an accumulated conversation.

Changes included in this audit:
- The runtime now exposes the native conversation token count through LiteRT-LM 0.19.1 Conversation.getTokenCount().
- Conversation state is scheduled for rotation at 1,150 tokens, below the 2,048-token maximum.
- Up to six recent messages are carried into the new system prompt as a short quoted history reference; the current user request is excluded from that history reference.
- Skill-reference instructions are capped at 800 total characters per turn.
- Memory references are capped at four entries and 300 total characters per turn.
- Serialized tool results are capped at 4,000 characters.
- History reference is capped at 600 characters.
- Added tests for threshold handling, prompt-history ordering/exclusion/escaping and gateway token-count exposure.

API compatibility note:
The application pins LiteRT-LM 0.19.1. That version exposes Conversation.getTokenCount(). Its Message type does not include the newer finishReason property found in later source, so the implementation uses only APIs available in the pinned dependency.

Remaining risk:
A single complex continuation prompt can still exceed the model context if the user submits unusually long content or if the system prompt, tool results and action context combine near their limits. The app must be tested with long multi-turn sessions, multiple tool continuations and real device inference. Token rotation reduces accumulation; it is not a guarantee that every individual prompt fits.

Required acceptance:
- Run long on-device conversations with tools, imported skills and saved memory enabled.
- Confirm rotation occurs before the KV cache reaches the hard limit.
- Verify follow-up references survive compaction and that pending actions remain tied to the current user request.
- Capture model load latency and token counts across repeated rotations.

## Additional performance concern

The existing 1,001-item emulator scrolling benchmark missed its 16 ms frame-time target. The 13 December report explicitly says this was an emulator result, not physical-device acceptance. Three warm ARM64 physical-device runs remain necessary before diagnosing or closing the performance issue.

## Changed source and tests in this audit

- AgentConversationRuntime.kt
- AgentConversationBudgetPolicy.kt (new)
- AgentConversationBudgetPolicyTest.kt (new)
- AgentConversationGatewayTest.kt
- LocalAgentViewModel.kt
- LocalAgentRules.kt
- AgentMemoryPolicy.kt
- AgentToolResultSanitizer.kt
- AgentResponseParserTest.kt
- AgentEditorModelActionPolicy.kt (new)
- AgentEditorModelActionPolicyTest.kt (new)
- AuraEditorScreen.kt
- GalleryScreen.kt

## Acceptance checklist

- [ ] Live Colab GPU edit succeeds on a fresh runtime and after runtime restart.
- [ ] People scan is evaluated against a labelled, representative library.
- [ ] Crop selection can be moved/resized and preview matches exported pixels.
- [ ] Two edit/save cycles work consecutively on the affected handset without process restart.
- [ ] Editor chat loads an installed LiteRT model without attempting another download.
- [ ] Long local conversations rotate before the 2,048-token context ceiling and follow-up turns remain correct.
- [ ] Full Android verification and API 34/API 36 instrumentation pass after the changes.
