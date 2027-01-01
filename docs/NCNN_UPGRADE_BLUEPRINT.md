# Aura AI Gallery — NCNN Vision Engine Upgrade Blueprint

**Created:** 8 December 2026  
**Target branch:** `main`  
**Status (31 December 2026):** Waves 0–1 are implemented; Wave 2 runtime lifecycle/device-policy foundations and Wave 3 empty catalog/model-delivery foundations are present. No model is registered and no user-facing NCNN inference feature is enabled; physical ARM64/Vulkan and model-quality acceptance remain open.  
**Scope:** Optional on-device computer-vision and image-enhancement runtime for Android

## 1. Executive decision

Introduce Tencent NCNN as an additional, isolated inference backend named **Aura Vision Engine**. Do not replace LiteRT-LM, MediaPipe, ML Kit or ONNX Runtime, and do not migrate existing features merely to standardize runtimes.

The first feature candidates are:

1. **Portrait / foreground segmentation** — candidate Android reference: [ncnn_Android_RobustVideoMatting](https://github.com/FeiGeChuanShu/ncnn_Android_RobustVideoMatting).
2. **Photo super-resolution** — candidate model and implementation reference: [RealSR ncnn Vulkan](https://github.com/nihui/realsr-ncnn-vulkan).
3. **Low-light / dehaze enhancement** — research reference: [ncnn-picture-enhancement](https://github.com/JuZiSYJ/ncnn-picture-enhancement).
4. **Video frame interpolation** — later research only: [RIFE ncnn Vulkan](https://github.com/nihui/rife-ncnn-vulkan).

The `awesome-ncnn` repository is a discovery catalogue, not a maintained SDK or a production-ready dependency. Its latest recorded catalogue commit is 5 January 2023. Use it to identify candidate projects, then validate each underlying repository, model, license, Android build and device behavior independently.

## 2. Non-negotiable architecture rules

- **Additive runtime:** NCNN is optional. Existing gallery, Local Agent, AI Erase, scene recognition, face recognition and export workflows must continue to work if NCNN is absent or fails to initialize.
- **No silent replacement:** Existing ONNX/MediaPipe/ML Kit paths remain the source of truth until an NCNN candidate wins a measured comparison.
- **Local-first privacy:** source pixels, model inputs, masks and outputs stay on-device. No image or library metadata is uploaded by this integration.
- **Non-destructive editing:** every generated result is a new MediaStore derivative; never overwrite the source. Reuse the current Room-backed version-history workflow.
- **Capability-based backend selection:** Vulkan is selected only after the actual packaged NCNN runtime initializes and reports a usable Vulkan device. Android's feature declaration or GPU brand alone is not proof.
- **CPU fallback:** if Vulkan is unavailable, unsupported, loses the device, or fails during initialization, the task may use CPU only when the same model's CPU path is supported and the operation has not already committed a derivative.
- **No driver sideloading:** do not bundle or require Turnip, custom vendor drivers, momoten, OpenCL driver replacement or rooted-device changes. System Vulkan only.
- **No unverified binaries:** do not commit NCNN archives, shared libraries, model weights or generated APKs. Pin upstream release, asset name, SHA-256 and license provenance before build integration.
- **No database migration for the runtime foundation:** keep Wave 0/1 policy and native-runtime metadata out of Room. Add schema only when a real user-visible feature needs persisted analysis/version data.
- **Bounded native resources:** inference must be cancellable, serialized or explicitly concurrency-limited, and release `ncnn::Net`, Vulkan resources, temporary Mats and JNI references on every exit path.

## 3. Current Aura baseline and integration boundary

The live repository at the start of this work was `samredwings/Aura-AI-Gallery`, branch `main`, HEAD `8b66727416e58daf6b506d1fe076cd9d5e3ee6a1` (8 December 2026).

| Existing subsystem | Current implementation | NCNN decision |
|---|---|---|
| Local Agent | Qwen3 0.6B through LiteRT-LM | Keep unchanged; NCNN is not the chat runtime |
| AI Erase | ML Kit OCR selection + LaMa ONNX inpainting; optional explicit Colab route | Keep unchanged initially; do not claim generic prompt editing |
| Scene recognition | MediaPipe MobileNet V3 feature embeddings | Keep as baseline; compare only if an NCNN model provides a distinct measurable benefit |
| Face detection | ML Kit Face Detection | Keep unchanged in this project |
| Face embeddings | OpenCV Zoo SFace through ONNX Runtime | Keep unchanged; biometric pipeline migration is out of scope |
| Image editor/export | Existing Kotlin/Compose pipeline and MediaStore derivative/version history | Add new tools through existing editor/export contracts |
| Model management | WorkManager, SHA-256 verification, internal model storage and device eligibility gates | Reuse patterns, but do not overload AgentModelCatalog with vision-runtime binaries |

Aura currently has one Android application module, minSdk 26, compile/target SDK 36, Java 17, Kotlin 2.3.20, AGP 8.13.2 and NDK ABI filters for `arm64-v8a`, `armeabi-v7a` and `x86_64`. There is no checked-in native CMake project or NCNN runtime dependency at the baseline.

The first integration must prove that the new native library does not alter startup, existing model initialization, Room schema, permissions or Local Agent behavior.

## 4. Proposed architecture

```text
Compose editor / selected analysis action
                  |
         Kotlin use-case contract
                  |
         Aura Vision Engine
          |               |
  Model registry      Execution policy
          |               |
  Verified model     Native capability probe
  + metadata          /             \
                    Vulkan           CPU
                      \              /
                       JNI bridge
                          |
                   Tencent NCNN
                          |
                 model .param + .bin
```

### Kotlin boundary

Create an isolated package under:

`app/src/main/java/ai/sakana/aura/gallery/data/vision/ncnn/`

Responsibilities:

- describe model requirements and installed state;
- check supported ABI, RAM and app-heap floor;
- accept a native runtime capability snapshot;
- produce an explicit CPU/Vulkan execution plan;
- expose inference through typed use cases, not raw JNI calls from Compose;
- propagate coroutine cancellation and structured errors;
- report timing, backend and model ID to local diagnostics without logging media content.

### Native boundary

Create `app/src/main/cpp/CMakeLists.txt` and a small JNI bridge only after the exact official NCNN Android package is pinned and verified. The bridge owns native `ncnn::Net` instances and must not expose C++ pointers to Kotlin.

Suggested surface (names may be refined during implementation):

- `nativeRuntimeVersion()`
- `nativeVulkanDeviceCount()`
- `nativeCreateSession(modelParamPath, modelBinPath, backend, threadCount)`
- `nativeRun(sessionId, inputBytes, width, height, pixelFormat)`
- `nativeReleaseSession(sessionId)`

Do not implement a fake "loaded" status. Missing native library, JNI symbol mismatch, model parse failure or a failed Vulkan probe must be represented as unavailable and must not crash app startup.

### Model package and integrity

A model is a versioned, signed-off package consisting of at least:

- immutable model ID and semantic/version identifier;
- source repository and exact upstream commit/release;
- `.param` and `.bin` filenames and independent SHA-256 hashes;
- input size, color order, normalization, output tensor mapping and expected output shape;
- supported backends/ABIs and per-model RAM/app-heap floor;
- weight license, source-code license and redistribution status;
- golden input/output test vectors and preprocessing reference.

Download into an internal temporary file, verify length and SHA-256, then atomically install. Never load a partial download. Do not reuse the existing Local Agent model IDs or overwrite its cache.

## 5. Detailed implementation waves

### Wave 0 — Architecture and execution-policy foundation

**Status: started in this commit.**

Deliverables:

- this blueprint and cross-links from project roadmap/documentation;
- pure Kotlin NCNN execution policy independent of Android and JNI;
- fail-closed checks for missing native runtime, unsupported ABI, unknown/insufficient RAM and unknown/insufficient app heap;
- Vulkan preference only when a real native probe reports the Vulkan backend ready;
- CPU fallback in the plan when Vulkan was selected;
- unit tests covering each branch.

Exit gate:

- policy tests pass;
- no NCNN binary is packaged yet;
- no existing gallery or model path changes;
- documentation clearly states that native inference is not available yet.

### Wave 1 — Pin and integrate the official Android runtime

**Implementation status (8 December 2026):** The official 20261020 Android Vulkan archive is pinned in Gradle with SHA-256 `6e0c5f9b397faf32b923de2ef6210af9bf375851869dceff06a8005331981086`. The build uses Android NDK `30.0.16248370` and CMake `3.22.1`; a verified download/extraction task with archive-root stripping and path-traversal checks, ABI-specific CMake package lookup, JNI runtime/version/CPU/Vulkan probe, R8 keep rule, Android instrumentation smoke test and upstream license bundle at `app/src/main/assets/licenses/ncnn-LICENSE.txt` are committed. Local validation passed: `:app:check`, `:app:lint`, debug/release JVM suites (319/319 each), `:app:compileDebugAndroidTestKotlin`, debug and minified release APK assembly, and 40/40 connected Android 15/API 35 emulator tests including the NCNN JNI probe. Both APK variants contain `libaura_ncnn.so` for arm64-v8a, armeabi-v7a and x86_64. The debug app installed and launched without a fatal startup exception. GitHub Actions and physical-device Vulkan/thermal acceptance remain separate gates. No NCNN model inference feature is exposed yet.

Deliverables:

1. Select an official Tencent/ncnn Android prebuilt release and exact asset. Initial research candidate: release tag `20261020`, commit `7e36d25`, asset `ncnn-20261020-android-vulkan.zip`. Re-check the release page when implementing; do not assume this candidate remains latest.
2. Verify the downloaded archive against a committed, independently checked SHA-256 value. If upstream does not publish a checksum, retrieve the asset from the canonical official release, calculate it, record the source URL and verify the same digest independently before pinning.
3. Record the upstream NCNN BSD-3-Clause license and bundled third-party notices. The initial integration commits the official `LICENSE.txt` as `app/src/main/assets/licenses/ncnn-LICENSE.txt`.
4. Add a reproducible download/extract Gradle task or a controlled CI setup step. Do not store the archive or extracted binary libraries in Git.
5. Add CMake `find_package(ncnn REQUIRED)` using the Android package's ABI-specific `lib/cmake/ncnn` path. Let NCNN's exported config establish transitive Vulkan/glslang link dependencies; do not manually guess static-link order.
6. Build the JNI bridge for Aura's supported ABIs; confirm the final package contains only the matching ABI libraries.
7. Probe NCNN version, CPU availability and Vulkan device count without running inference.
8. Add a native smoke test and instrumentation test for missing-runtime handling, JNI loading, Vulkan probe, session cleanup and CPU-only execution.
9. Preserve app startup when native initialization is skipped or fails.

Exit gate:

- debug and minified release APKs build;
- CI verifies every expected ABI and native dependency;
- an API 35 emulator loads the native bridge and exercises a CPU smoke path;
- a physical ARM64 device verifies native load and Vulkan capability reporting;
- a CPU-only or Vulkan-unavailable device selects CPU without a crash;
- no app-startup regression and no existing unit/instrumentation regression.

### Wave 2 — Runtime lifecycle and device policy

Deliverables:

- native runtime lifecycle owned by an application-scoped manager;
- explicit states: not installed, loading, ready, unavailable and failed;
- device profile based on supported ABI, reported total RAM, app heap and native capability probe;
- per-model requirements, not a global hard-coded device threshold;
- explicit thread-count policy and a bounded inference semaphore;
- cancellation and cleanup on screen exit, process shutdown and model replacement;
- no long-running native inference on the main thread;
- local diagnostic events containing model ID, runtime version, backend, elapsed time and failure code only.

Exit gate:

- concurrent calls cannot corrupt/reuse a released native session;
- cancellation releases temporary resources;
- stale native results cannot overwrite a newer edit;
- no media paths, prompts, pixel data, masks or embeddings appear in logs.

### Wave 3 — Model registry and secure model delivery

Deliverables:

- separate `NcnnModelCatalog`, `NcnnModelManager` and WorkManager download worker;
- per-model input/output contract and compatibility floor;
- pinned source, commit, license and model hashes;
- internal app-private storage and atomic installation;
- checksum corruption, interrupted download, duplicate scheduling, cancellation, disk-full and retry tests;
- model removal and version replacement that do not break active sessions;
- an opt-in download UI with size, purpose, license link and compatibility reason.

Initial registry remains empty until a model passes the provenance and license gate. Never infer a model's license from NCNN's license.

Exit gate:

- valid weights install atomically;
- modified/truncated weights are rejected;
- an interrupted download never becomes loadable;
- unsupported devices do not download large model files;
- network access is needed only for first download/update, not inference.

### Wave 4 — First user feature: portrait / foreground segmentation

Primary research candidate: [FeiGeChuanShu/ncnn_Android_RobustVideoMatting](https://github.com/FeiGeChuanShu/ncnn_Android_RobustVideoMatting). Its README describes an Android NCNN demo dependent on NCNN and opencv-mobile, with the single-frame MobileNetV3 model implemented and temporal mode still listed as TODO.

Work:

- inspect the exact model architecture, preprocessing, output alpha/mask and temporal-state requirements;
- validate model-weight and source-code licenses; the candidate repository did not expose a root LICENSE file during this review, so treat it as a reference only until permission is resolved;
- first integrate a single still-image segmentation model, not video temporal matting;
- return a bounded alpha mask in original image coordinates with correct EXIF orientation and aspect ratio;
- integrate as a reviewable selection mask in the existing editor;
- let the user brush-add/erase the mask before any export;
- preserve alpha and create a new MediaStore derivative through the existing exporter/version history.

Tests:

- portrait, multiple people, small subject, hair edges, motion blur, low light, complex background, no-person and extreme aspect-ratio corpus;
- alpha range/shape, image orientation and mask alignment;
- no mutation of source pixels;
- CPU/Vulkan output comparison and cancellation/resource-release coverage.

Exit gate:

- license and model provenance signed off;
- labelled mask-quality report reviewed;
- mask is aligned to source after EXIF transforms;
- editor preview and exported derivative use the same mask;
- physical-device memory, latency, battery and thermal tests pass.

### Wave 5 — Second user feature: super-resolution

Primary research candidate: [nihui/realsr-ncnn-vulkan](https://github.com/nihui/realsr-ncnn-vulkan). The reviewed repository describes a command-line RealSR implementation with 4× scaling, tile-size and GPU selection options; it is not a drop-in Android editor module.

Work:

- select a model whose weights can be redistributed under Aura's intended distribution terms;
- port inference into the NCNN Android session rather than invoking a desktop executable;
- implement image tiling/overlap to bound memory and avoid seams;
- define supported input dimensions, scale factors, color space, alpha handling and output limits;
- provide a before/after preview and estimated output dimensions/storage;
- save as a separate versioned MediaStore derivative.

Tests:

- small/large images, portrait/landscape, JPEG artifacts, noise, detailed textures, text, faces, transparent PNG and tile boundaries;
- compare NCNN CPU and Vulkan outputs;
- compare quality, memory, latency and output size against a documented baseline;
- verify source byte hash unchanged and derivative history persisted.

Exit gate:

- model license and provenance approved;
- tiled inference has no visible seams on the evaluation corpus;
- no out-of-memory on the supported device tier;
- performance benefit or quality improvement justifies the added package/model size.

### Wave 6 — Optional enhancement models

Research candidate: [JuZiSYJ/ncnn-picture-enhancement](https://github.com/JuZiSYJ/ncnn-picture-enhancement), which lists dehaze, underwater enhancement and low-light models. The repository is an older demo and its README reports measurements only on a Xiaomi device with Snapdragon 845; those numbers are not Aura benchmarks.

For each model separately:

- validate model provenance, license and expected output range;
- create separate operation/model IDs;
- add a neutral preview and strength control only if the model supports it;
- prevent chained enhancement from overwriting originals;
- test color shifts, halos, noise amplification, banding and skin-tone fidelity;
- benchmark current Android devices before making it discoverable.

Do not package all candidate models together. Ship only the models that pass the same quality and size gates.

### Wave 7 — Video inference (deferred)

Research candidate: [nihui/rife-ncnn-vulkan](https://github.com/nihui/rife-ncnn-vulkan).

Do not begin until image inference is stable. Video work needs a separate bounded pipeline for frame decoding, timestamp management, memory/backpressure, audio passthrough, cancellation, output muxing and temporary-file cleanup. Existing gallery video sampling limits are not a video-editing pipeline.

### Wave 8 — Hardening and staged release

Required matrix:

- ARM64 Adreno / Qualcomm;
- ARM64 Mali / other vendor where available;
- ARM64 with Vulkan unavailable or failed;
- x86_64 API 35 emulator;
- low-memory device profile;
- API 26 minimum-OS smoke test plus current target API acceptance.

Measure and publish:

- native APK size delta by ABI;
- cold runtime initialization;
- model load and warm-up time;
- CPU and Vulkan p50/p95 inference latency;
- peak Java heap and native PSS;
- battery/thermal behavior over repeated operations;
- cancellation latency and resource reclamation;
- quality results on a labelled corpus;
- crash/OOM/fallback rates.

Keep every new feature behind a remote-independent local feature flag. Default to disabled until model files, quality evaluation and physical-device acceptance are complete. Do not require a network account or cloud inference.

## 6. Build, ABI and CMake policy

- Keep Aura's existing minSdk 26 and Java 17 baseline unless a verified NCNN requirement forces a reviewed change.
- Start with ARM64 as the first physical-device acceptance ABI, but preserve the existing universal ABI packaging contract. If an ABI lacks a valid NCNN package, report it as unsupported rather than shipping a mismatched binary.
- Use the exact NDK/CMake version already selected by the repository CI; record it before upgrading.
- Use NCNN's exported CMake package and imported targets. Official documentation places the Android Vulkan package's `ncnnConfig.cmake` below the ABI directory and recommends `find_package(ncnn REQUIRED)`.
- Avoid OpenCV in the first bridge unless a model's preprocessing genuinely requires it. The Awesome-NCNN FAQ documents C++ RTTI/exceptions mismatches between NCNN and OpenCV Android prebuilt packages; if OpenCV is later needed, align `-frtti` and exception settings across native dependencies.
- Keep CPU-only NCNN packaging as a supported fallback if a device/build configuration cannot use Vulkan.

## 7. Testing and acceptance strategy

| Layer | Required checks |
|---|---|
| Pure Kotlin unit | ABI/RAM/heap eligibility, backend choice, fallback, invalid model specs |
| Native unit/smoke | NCNN version, CPU inference, Vulkan init/probe, model parse failure, session teardown |
| JNI instrumentation | bridge load, argument bounds, error translation, cancellation, no leaked native sessions |
| Model contract | hashes, input normalization, tensor shapes, output ranges and golden vectors |
| Image integration | EXIF/orientation, crop, color channels, alpha, tile edges, source immutability |
| MediaStore | derivative publication, pending-row cleanup on failure, Room version-history linkage |
| Performance | real devices, warm/cold runs, p50/p95, memory/PSS and thermal loop |
| Regression | existing unit suite, API 35 connected tests, release build, ABI packaging and app launch |

A model must not be marked available solely because it downloads or parses. It must pass a golden-vector test, image integration test, labelled quality review and a physical-device execution pass.

## 8. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Vulkan driver instability | real probe, CPU fallback, no driver replacement, physical-device matrix |
| Native crashes / memory leaks | narrow JNI surface, scoped sessions, cancellation tests and native diagnostics |
| Model license incompatibility | separate source/weight/license sign-off before catalog entry |
| Large APK/model downloads | external pinned package, internal model download, per-feature opt-in |
| Competing inference runtimes | compare each model against current ONNX/MediaPipe path; keep only measurable wins |
| Incorrect image geometry | shared EXIF transform and pixel-level alignment tests |
| Regression in existing AI | additive package, no schema migration initially, feature flag and full existing test suite |
| Old example repositories | treat as references only; pin exact commit and audit code before copying |

## 9. Source and provenance register

| Source | Use | License / caution |
|---|---|---|
| [Tencent/ncnn](https://github.com/Tencent/ncnn) | Official runtime, Android packages and CMake config | NCNN source/binaries BSD 3-Clause; preserve bundled third-party notices |
| [Awesome-NCNN](https://github.com/zchrissirhcz/awesome-ncnn) | Candidate discovery only | Catalogue is stale; not a software dependency |
| [ncnn Android RobustVideoMatting](https://github.com/FeiGeChuanShu/ncnn_Android_RobustVideoMatting) | Portrait segmentation reference | No root LICENSE found in reviewed repository path; do not copy/redistribute before license review |
| [RealSR ncnn Vulkan](https://github.com/nihui/realsr-ncnn-vulkan) | Super-resolution reference | Repository source has MIT license; verify model-weight and upstream RealSR rights separately |
| [ncnn picture enhancement](https://github.com/JuZiSYJ/ncnn-picture-enhancement) | Enhancement research | No root LICENSE found in reviewed repository path; treat as reference only |
| [ncnn Android style transfer](https://github.com/nihui/ncnn-android-styletransfer) | Android native integration example | No root LICENSE found in reviewed repository path; treat as reference only |
| [NCNN Android build guide](https://ncnn.readthedocs.io/en/latest/how-to-build/how-to-build.html) | Native build process | Use current official documentation |
| [NCNN integration guide](https://github.com/Tencent/ncnn/wiki/use-ncnn-with-own-project) | CMake package integration | Use `find_package(ncnn REQUIRED)` and exported link dependencies |

## 10. Status and next action

**Implemented in source:** Wave 0 execution policy and tests; Wave 1 pinned official package, checksum-verified build download, CMake/JNI bridge, ABI packaging and native smoke tests; Wave 2 foundations in `NcnnRuntimeManager`/`NcnnRuntimeLifecycleController` with lazy state/probe and bounded permit; Wave 3 foundations in `NcnnModelCatalog`, `NcnnModelManager`, installer and WorkManager download worker with pinned artifact metadata, SHA-256, size checks and atomic installation.

**Intentionally not enabled:** `NcnnModelCatalog` contains no registered models. The catalog requires source license, weights license, pinned provenance, explicit redistribution approval, tensor contracts and device eligibility. No real model session/inference API or user-facing feature is enabled. Wave 2/3 are foundations, not full end-to-end acceptance.

**Next:** complete full session lifecycle/cancellation/stale-result acceptance; register a model only after source/weight licensing and provenance are established; validate corrupted/interrupted/disk-full/update behavior; then run physical ARM64 CPU/Vulkan compatibility, memory/thermal and labelled-quality/export acceptance. Emulator/native smoke tests are not physical-device or model-quality proof.

The upgrade is considered complete only when at least one useful image workflow has passed licensing, labelled quality, physical-device and non-destructive export acceptance—not merely when the C++ library links.
