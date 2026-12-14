# Aura Image Studio — first provider integration

## Delivered scope

The first Image Studio adapter supports **Hugging Face Inference text-to-image only** through the documented `https://router.huggingface.co/hf-inference/models/{model}` route and the `hf-inference` provider payload contract. It is deliberately not a general image editor or a generic Gradio Space client.

The user configures a Hugging Face access token with permission to call Inference Providers. Aura stores this token as AES-256-GCM authenticated ciphertext in app-private SharedPreferences, protected by a non-exportable Android Keystore key. Existing `EncryptedSharedPreferences` credentials are migrated before use; migration failure blocks access and saving rather than falling back to plaintext. See [Credential storage](CREDENTIAL_STORAGE.md). The token is never written to logs or included in generation metadata.

A generation sends the prompt and generation parameters to Hugging Face after an explicit confirmation in Image Studio. It does not attach or upload a gallery image or mask in this workflow. The provider may apply its own account, quota and billing rules. The initial model selection is `stabilityai/stable-diffusion-3-medium-diffusers`, which is listed in Hugging Face’s current text-to-image provider mapping for `hf-inference`. Users may choose another Hub model, but it must be listed for this provider and task; a syntactically valid Hub model ID does not guarantee provider availability.

Supported request parameters are model ID, prompt, optional negative prompt, width, height, inference steps, guidance scale and optional seed. Aura validates input sizes before the network call, cancels the HTTP call when the coroutine is cancelled, disables automatic POST retries in the shared client, caps the response at 20 MiB and validates its MIME type and decoded dimensions before saving.

The generated file is a new MediaStore item under `Pictures/Aura AI Generated`. The source gallery is never overwritten. A Room `MediaVersionEntity` records the prompt, model identifier, operation and timestamp. A Room failure removes the just-created MediaStore output rather than leaving an untracked partial result.

## Not included in this adapter

- Image-to-image variation or editing.
- Masked inpainting or AI Erase.
- Video generation or keyframe generation.
- Generic Gradio/Spaces support. Each Space can define its own API schema and must be inspected and explicitly adapted before Aura can safely call it.
- LocalDream integration. A verified Android-facing local API, app/service contract and supported-device runtime have not been established by this change.
- Automatic `AURA_JOB` provenance from a full generation-job pipeline. The prompt/model metadata is recorded in the media-version history, but this does not create a full generation lineage graph.

These capabilities must not be presented as available until their provider contracts, output handling, credentials, privacy behavior and regression tests are implemented. The app currently has a separate on-device LaMa AI Erase workflow and the existing explicit Colab edit workflow; those do not make the Image Studio adapter an image-to-image model.

## Verification boundary

The provider validation rules, UI, Kotlin compile and Android unit tests are covered by the local Android checks. No live generation request was made because a user token/model entitlement was not supplied to the build environment. A real device, account permissions, current model routing, returned image quality and provider billing remain acceptance checks.

## Provider reference

- [Hugging Face — Text to Image task and Inference Providers](https://huggingface.co/docs/inference-providers/tasks/text-to-image)
- [Hugging Face — Inference SDK `hf-inference` provider implementation](https://github.com/huggingface/huggingface.js/blob/main/packages/inference/src/providers/hf-inference.ts)
- [Hugging Face — Inference Providers overview](https://huggingface.co/docs/inference-providers/index)
