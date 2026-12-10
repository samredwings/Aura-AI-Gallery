# Aura AI Gallery audit reconciliation — 8 December 2026

Repository: `samredwings/Aura-AI-Gallery`  
Reviewed baseline: `f9b6ded7571469f8756d283189a67b1b8b2f7325` (`main`)  
Prior audit baseline: `2d6e4cf677098931c02065dbc723353adadf59fc`

This reconciliation compares the uploaded Live Repository Risk & Gap Audit and the earlier Full Build Audit with the actual source tree at the reviewed baseline. It does not treat an audit statement as current merely because the report names the current commit.

## Findings that were already fixed before this reconciliation

| Finding | Source evidence at baseline | Disposition |
|---|---|---|
| PRIV-01 diagnostic logs persisted raw | `DiagnosticFileTree.log()` redacts both message and throwable stack trace before calling `DiagnosticLogStore.append()` | Stale finding; added redaction regression tests |
| NET-01 unbounded Colab health body | `ColabBridgeClient` reads through a byte-counting 64 KiB bound; `NetworkModule` disables HTTP and SSL redirects | Stale finding |
| MODEL-01 cached model only size-checked | `AgentModelManager.modelFile()` calls `AgentModelDownloadIntegrity.isUsableModelFile()` with the catalog SHA-256 | Stale finding |
| EXPORT-01 all edits lose alpha | `ExportImageFormatPolicy` selects PNG for alpha-bearing output and JPEG otherwise | Stale finding; corrected Settings copy |
| DIAG-02 one archived log only | `DiagnosticLogStore` retains the current file plus up to seven archived segments; exporter reads all retained files | Stale finding |
| INTEG-01 pending actions are memory-only | Proposal path persists via `replacePendingActions()`; approval uses transactional `takePendingActions()`; restore reads pending rows on ViewModel initialization | Integration path present in source; process-death/device test remains desirable |
| INTEG-02 Colab health lifecycle not wired | `LocalAgentViewModel` runs a 60-second monitor and resume check; `GalleryRoute` calls `onAppResumed()` on ON_RESUME and `onAppBackgrounded()` on ON_PAUSE | Stale verification gap |
| Earlier C-01 decoder key order | Current decoder scans top-level keys and has key-order regression tests | Fixed |
| Earlier C-03 health never rechecked | Current monitor plus lifecycle callbacks are present | Fixed |
| Earlier M-01 observer leak | `GalleryViewModel.onCleared()` removes the observer | Fixed |
| Earlier M-05 pending actions lost on process death | Room entity/DAO and ViewModel persistence/restore path are present | Fixed in source; add process recreation acceptance coverage |
| Earlier M-06 message history unbounded | `AgentMessageDao.appendMessage()` accepts a retention limit and deletes beyond the newest 500 | Fixed |
| Earlier M-07 DI modules missing | `DatabaseModule` and `NetworkModule` exist | Obsolete claim |
| Earlier C-02 Generation Intelligence schema was dead code | `GenerationIntelligenceRepository`, `GenerationIntelligenceViewModel`, and `GenerationIntelligenceScreen` connect Room-backed metadata, character, relationship, and video-keyframe data to the app | Obsolete claim |
| Earlier M-02 raw Colab HTTP client | `ColabBridgeClient` uses the injected OkHttp client and shared connection pool | Fixed |
| Earlier N-01 escaped test filename | Current MediaStore test uses normal Kotlin interpolation for its unique source filename | Fixed |
| Earlier N-02 explicit HTTPS port 443 rejected | `ColabEndpointRules` accepts the default `:443` port | Fixed |
| Earlier N-05 secure storage startup errors hidden | Hugging Face and Colab stores expose initialization errors and retry actions; this change also distinguishes later read failures | Fixed in source |
| Earlier N-06 catalog SHA-256 unused | Cached model readiness checks use the catalog SHA-256 before the model is accepted | Fixed |
| Earlier N-07 native ProGuard coverage unknown | Current rules include MediaPipe, LiteRT-LM, ONNX and NCNN JNI coverage; minified release packaging passed in run #350 | No current gap confirmed |
| Earlier N-04 stale roadmap baseline | Roadmap status text is refreshed in this reconciliation | Corrected |
| Earlier N-08 no signed-release workflow | Added tag-triggered signed-release workflow; it requires the documented GitHub Actions signing secrets and a first tagged-release verification | Workflow added; signing secrets and release run remain pending |
| Earlier N-03 monolithic GalleryScreen | `GalleryScreen.kt` remains approximately 80 KB and combines many presentation responsibilities | Maintainability debt intentionally deferred; separate refactor needed |

## Findings confirmed at the baseline and fixed in this change set

| Finding | Fix |
|---|---|
| AGENT-01 streaming message could silently stop at the 16 KiB preview cap | Decoder now exposes a truncation state, distinguishes a complete message at the cap from an over-limit message, and the streaming UI shows an explicit preview-limit notice |
| CREDS-01 encrypted preference read failures looked like missing credentials | Added a typed secure-read result. Hugging Face and Colab stores retain a generic read-error state distinct from an absent credential; Image Studio, Aura Agent, and AI Erase surface the storage error without exposing secret values |

## Additional report mismatches corrected

- Settings previously described all edited exports as JPEG although alpha-bearing output is PNG.
- Aura Agent setup text said editor upload was a future integration, although the AI Erase flow already calls `ColabBridgeClient.executeInpaint()` and uploads the selected image and reviewed mask only after the user starts the cloud action.

## Verification boundaries

The reviewed audit baseline's GitHub Actions run #350 succeeded. The later secure-read, stream-limit, redaction and release-workflow changes are present on main at application-source revision `6569ea05946caf5289e0f77f9c6ff55fae18ccb0`; [workflow run #355](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/48098462870) completed successfully on that exact SHA. Subsequent reconciliation commits changed documentation only and did not alter the tested application source. All three jobs passed: `verify`, Android API 36 instrumentation and Android API 34 instrumentation. This verifies the configured CI checks, not physical-device acceptance, live network capture, or every possible Android Keystore failure mode. The signed-release workflow still requires the documented repository secrets and a tagged release to verify publication.
