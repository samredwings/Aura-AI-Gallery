# Local model device compatibility

**Reconciled:** 20 December 2026

Aura keeps the gallery usable on supported Android installations even when a device cannot run one of the optional local AI models. Model eligibility is checked independently for Qwen3.5 chat and LaMa inpainting. An unsupported model is not queued for download, is not returned as an available runtime file, and is rejected again by the download worker as a defence-in-depth check.

## Eligibility floors

| Model | Minimum reported device RAM | Minimum Android app heap | Minimum available RAM | Required ABI |
|---|---:|---:|---:|---|
| Qwen3.5 0.8B (LiteRT-LM 0.20.1) | 4,096 MiB | 256 MiB | 1,536 MiB | `arm64-v8a` or `x86_64` |
| LaMa Inpainting (ONNX) | 3,072 MiB | 192 MiB | 512 MiB | `arm64-v8a` or `x86_64` |

The built-in chat default is the 464 MiB `Qwen3.5-0.8B_mixed48_h1024.litertlm` bundle from Hugging Face (Apache-2.0). It requires LiteRT-LM 0.20.0 or later; Aura pins 0.20.1. These values are conservative engineering eligibility heuristics for the current model files and CPU runtimes. They are not vendor-certified minimums, benchmark results, or a promise that inference will be fast or stable on every eligible phone. A device can pass the static gate and still experience memory pressure, thermal throttling, slow inference or runtime-specific errors.

## Imported LiteRT-LM chat models

Aura accepts compatible `.litertlm` chat model bundles up to 4 GB. The file extension alone does not guarantee that a model architecture or tokenizer is supported by the installed LiteRT-LM runtime. Custom models are integrity checked at import and must pass the same device checks as the built-in chat model. Aura estimates available-memory need at 1.5× the rounded model size, with a floor of 1,024 MiB. A 3 GB decimal file therefore needs about 4.3 GB of currently available RAM before loading. This is an eligibility guard, not a guarantee that a given phone can initialize or run the model. LiteRT-LM is currently configured for CPU inference.

## How Aura evaluates a device

The app reads three local platform properties:

1. **Total physical RAM:** `ActivityManager.MemoryInfo.totalMem`, converted to MiB.
2. **Currently available RAM:** `ActivityManager.MemoryInfo.availMem`, converted to MiB, for the live-memory floor.
3. **Application heap class:** `ActivityManager.memoryClass`, in MiB for the app process.
4. **Supported ABIs:** `Build.SUPPORTED_ABIS`.

All model requirements must pass. An ABI intersection is required; 32-bit-only devices do not qualify, even though the base application still includes an `armeabi-v7a` APK ABI. If Android does not report usable total RAM, Aura fails closed rather than guessing.

Compatibility is evaluated in `AgentModelManager` before an existing model is exposed or a new download is queued. `AgentModelDownloadWorker` repeats the check before opening a network connection. The Local Agent and AI Erase screens show the unsupported reason and do not present an actionable download control for that model.

## What this gate does not do

- It does not prevent installation or normal gallery use on a 32-bit or lower-memory phone.
- It does not reserve RAM or guarantee that other apps will not create memory pressure.
- It does not measure GPU/NPU capability; the current Qwen3.5 and LaMa paths are configured for CPU execution.
- It does not predict inference latency, battery drain, thermal behavior, or output quality.
- It does not replace checksum verification, download integrity checks or native-runtime error handling.

## Verification

The pure policy tests cover the configured RAM and app-heap boundaries, 32-bit-only ABI rejection, missing RAM information and supported-device acceptance:

```bash
./gradlew --no-daemon :app:testDebugUnitTest
```

The GitHub Actions workflow also compiles, tests and builds the Android APKs. That CI run does not represent a real phone. Before widening or lowering these thresholds, test representative physical devices in each target class and record:

- Manufacturer/model, Android version/API and `Build.SUPPORTED_ABIS`.
- Reported total RAM and application heap class.
- Download success, checksum validation and install/restart behavior.
- Model initialization and repeated inference with a representative gallery workload.
- Peak memory, latency, battery use and thermal behavior.

Record failed or unsupported device classes explicitly. Passing the static policy test alone does not close the physical-device acceptance gate.
