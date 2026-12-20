# Aura Image Studio — Hugging Face text-to-image and image-to-video

Image Studio exposes two separate Hugging Face Inference workflows. Text-to-image sends a prompt and settings; image-to-video uploads only the photo the user explicitly selects. Both use the user's Hugging Face token, stored as AES-256-GCM authenticated ciphertext in app-private SharedPreferences behind a non-exportable Android Keystore key. Existing EncryptedSharedPreferences credentials are migrated before use; migration failure blocks access and saving rather than falling back to plaintext. See [Credential storage](CREDENTIAL_STORAGE.md). Tokens are not written to logs or generation metadata.

## Text-to-image

Text-to-image uses the `https://router.huggingface.co/hf-inference/models/{model}` route and the `hf-inference` provider payload contract. The default model is `stabilityai/stable-diffusion-3-medium-diffusers`. The user sends a prompt, optional negative prompt and generation parameters only; this workflow does not upload a gallery photo or mask.

The UI offers square output size choices of 512, 768 or 1024 pixels, inference steps, guidance scale and optional seed. The request validates field bounds, propagates coroutine cancellation to the HTTP call, disables automatic POST retries, caps the image response at 20 MiB and validates MIME type and decoded dimensions before saving.

A generated image is written as a new MediaStore item under `Pictures/Aura AI Generated`. A Room `MediaVersionEntity` records prompt, model identifier, operation and timestamp. The source gallery is never overwritten. If Room cannot record the saved derivative, the just-created MediaStore item is removed rather than leaving an untracked result.

## Image-to-video

The separate **IMAGE → VIDEO** mode begins with one photo the user explicitly selects. The default Hub model ID is `Wan-AI/Wan2.2-I2V-A14B`. Aura does not assume that the Hub ID is directly callable through Fal: before submitting a generation, it queries the model's Hugging Face Hub `inferenceProviderMapping` and accepts only a `fal-ai` mapping whose task is `image-to-video`, whose status is `live`, and whose `providerId` passes the client-side format check.

Aura sends the request through the authenticated Hugging Face Fal queue route. It follows only HTTPS response URLs on `router.huggingface.co` and validates the queue path before polling status and retrieving the completed MP4. Invalid/rejected tokens, missing provider credits, unavailable model/provider mapping, rate limits, HTTP errors, unknown queue states, timeouts, insecure/unexpected queue hosts, invalid result URLs, non-MP4 payloads and over-limit downloads are surfaced as errors rather than successful generation.

Only the selected photo is uploaded. Before the request, Aura rejects input above 24 megapixels, applies EXIF orientation, scales the longest edge to no more than 2048 pixels, re-encodes the image as JPEG to remove embedded location metadata, and rejects the prepared JPEG if it exceeds 12 MiB.

The motion prompt is limited to 2,000 characters, negative prompt to 1,000 characters, frame count to 17–81, inference steps to 10–40 and guidance scale to 1–12. The generated MP4 is limited to 350 MiB and must contain the MP4 `ftyp` box before import.

The generated video is written as a new MediaStore item under `Movies/Aura AI Generated`. A Room `MediaVersionEntity` records the selected source URI, operation, prompt, model/provider identifier and timestamp. A Room failure removes the newly written video. The original photo is not modified. The confirmation dialog explains that the selected image, motion prompt and generation settings are sent to the Hugging Face Inference Providers Fal queue, and provider credits or charges may apply. Nothing is uploaded merely by entering Image Studio or selecting the mode.

## Not included

- Image-to-image variation/editing, masked inpainting or AI Erase through this adapter.
- Generic Gradio/Spaces support. Each Space needs a separately inspected and tested API schema.
- LocalDream integration. A verified Android-facing API, service contract and supported-device runtime have not been established.
- Automatic `AURA_JOB` provenance from a first-party generation-job pipeline. Output records include operation lineage and prompt/model metadata, not a full generation graph.

## Verification boundary

Provider mapping validation, UI state, Kotlin transport, request/result bounds and MediaStore save/cleanup contracts are covered by source tests. No paid live text-to-image or image-to-video request was initiated for this source review. A real Hugging Face token with Inference Providers permission, provider credits, current live model mapping, returned output quality, queue/status/result behavior and provider billing remain acceptance checks. Queue URL normalization still needs sanitized live fixtures before it can be called production-proven.

## Provider references

- [Hugging Face — Text to Image task and Inference Providers](https://huggingface.co/docs/inference-providers/tasks/text-to-image)
- [Hugging Face — Inference Providers overview](https://huggingface.co/docs/inference-providers/index)
- [Hugging Face — Fal provider routing](https://huggingface.co/docs/inference-providers/providers/fal-ai)
