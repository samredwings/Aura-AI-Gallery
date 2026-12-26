# Google Colab GPU Bridge

Aura AI Gallery includes an optional, user-owned Google Colab GPU bridge for devices that cannot run large image models locally. The Realme C71 profile keeps Qwen chat and LaMa removal on-device; the Colab runtime hosts SDXL inpainting.

## First-time setup

1. Open **Aura Agent → Google Colab GPU → Open Google Colab Notebook**.
2. In Colab, select **Runtime → Change runtime type → GPU** and save.
3. Run the setup cell. It pins the diffusion packages, import-checks the required API packages already present in Colab, and checks CUDA availability.

The setup cell pins only Diffusers, Transformers, Accelerate and Safetensors. It relies on the Colab image for FastAPI, Starlette, Uvicorn, `python-multipart`, Pillow, NumPy, OpenCV, PyTorch and CUDA; it import-checks FastAPI, Starlette, Uvicorn, `python-multipart` and the pinned diffusion packages without installing or version-pinning the Colab-provided runtime stack. **This is a known reproducibility gap:** the Colab-provided package versions and CUDA image are not frozen or constrained by an allowlist yet, so Phase A remains incomplete until a live Colab baseline is captured and an explicit supported-version policy is validated. The notebook repairs NumPy at its installed version and removes optional `torchao`; it does not install Real-ESRGAN/BasicSR by default, so dedicated 2× AI upscale may be unavailable. Cloudflare's pinned Linux AMD64 binary is verified using Python `hashlib`.
4. Run the server cell. It starts the API, waits for an authenticated local `/health` response, then starts the temporary Cloudflare quick tunnel. SDXL model loading runs independently in a background warm-up thread; the tunnel URL is published as soon as the API and tunnel are ready, without waiting for model initialization. `/health` reports `model_status` (`loading`, `ready` or `error`) separately from API `status`.
5. Copy `AURA_COLAB_URL` and `AURA_COLAB_TOKEN` from the cell output into Aura. Tap **Connect**.
6. Keep the Colab runtime alive while using it. Stop the runtime when finished; this revokes the temporary tunnel and token.

The notebook is at `tools/colab/aura_colab_bridge.ipynb` and can be opened directly with Google Colab from the repository.


## Bridge module layout

The notebook remains the user-facing Colab entry point. Its server cell downloads the implementation from the immutable `AURA_BRIDGE_SOURCE_REVISION` commit embedded in the notebook; it does not depend on a mutable `main` checkout. The Python source is divided into:

- `tools/colab/aura_bridge/api.py` — authenticated FastAPI routes, model setup and request validation.
- `tools/colab/aura_bridge/media.py` — reviewed-mask tracking and lossless inpainting-region composition.
- `tools/colab/aura_bridge/video_helpers.py` — FFmpeg filter graphs, audio replacement, PiP and rotation-aware dimensions.
- `tools/colab/aura_bridge/runtime.py` — Uvicorn/model/tunnel startup, readiness, rerun shutdown and process ownership.

The pinned revision is intentionally immutable. When the package changes, update the package source and tests first, then update the notebook's revision pin in a subsequent commit. The automated contract tests read the same modules the notebook downloads.



## Current bridge scope

The bridge has a working notebook endpoint and an Android transport client. AI Erase exposes an explicit **On-device** / **Colab GPU** engine choice. Selecting Colab does not upload anything by itself: the selected raster image and reviewed mask are sent only after the user taps the Colab action. The returned image is saved as a separate MediaStore derivative and a `media_versions` record; the source remains unchanged. Transport behavior is covered by unit tests, while a live Colab runtime is not part of the automated Android test suite. The current scope is:

- A per-session random bearer token generated inside the user's own Colab runtime.
- An HTTPS-only tunnel URL and authenticated `/health` handshake.
- Encrypted Android storage for the user's bridge URL and token.
- A Colab `/v1/edit` multipart endpoint accepting an RGB image, a white-on-black mask, and a text prompt. It inpaints a padded crop around the reviewed mask, composites generated pixels only inside that mask onto the full-resolution source, and returns lossless PNG output from `diffusers/stable-diffusion-xl-1.0-inpainting-0.1`. Results over the 40 MiB response cap are rejected with HTTP 413 rather than JPEG-reencoded.
- Request bounds: prompt up to 2,000 characters, image dimensions up to 4096 pixels / 16.7 megapixels, each image/mask upload up to 15 MiB, lossless PNG response up to 40 MiB, plus step, guidance and strength ranges.

The Android client now implements the authenticated multipart `POST /v1/edit` request, validates source and mask image bytes, enforces a 15 MiB limit for each upload, bounds the response to 40 MiB, applies connection/read timeouts, and validates that the response is a supported image. Its unit tests cover multipart construction, successful image responses, authentication and validation errors, other HTTP failures, and invalid response bytes.

The AI Erase screen calls `executeInpaint` when the user explicitly selects **Colab GPU** and starts the edit. It JPEG-encodes the selected image and PNG-encodes the reviewed mask, rejects either upload above 15 MiB, then validates that the returned PNG/JPEG dimensions exactly match the source dimensions before saving. A mismatch is rejected because it could misalign the user's reviewed mask. Cloud results are tagged with model ID `colab-remote-inpainting`; if the MediaStore derivative cannot be recorded in Room version history, the just-created derivative is removed rather than leaving an untracked result. The local LaMa route remains available as a separately selected engine; a Colab failure does not switch engines automatically.

## API contract

- `GET /health` — requires `Authorization: Bearer <token>`; returns `status`, `model`, `model_loaded`, and `gpu`.
- `POST /v1/edit` — the Android client requires the same bearer token and sends multipart fields:
  - `image`: original image file
  - `mask`: white editable region on black protected region
  - `prompt`: positive edit instruction
  - Optional `negative_prompt`, `steps` (10–35), `guidance_scale` (1–15), `strength` (0.1–1), `seed` (-1 for random)
  - Prompt limit: 2,000 characters. Input images are limited to 4096 pixels per edge and 16.7 megapixels total.
  - Android client defaults: 25 steps, guidance scale 7.5 and strength 0.95.
  - Android client limits: 15 MiB per uploaded image/mask, 40 MiB response, 20 s connect timeout, 10 min read timeout and 12 min image-call timeout. The notebook emits lossless PNG and returns HTTP 413 if the result exceeds 40 MiB.
  - Accepted response content types: PNG, JPEG or `application/octet-stream`; the current notebook AI Erase response is PNG and returned bytes must still have a valid PNG/JPEG signature.
- Video output must mux the processed video with the source audio. If FFmpeg cannot complete that mux, the endpoint returns an error rather than silently returning a silent video; shorter audio tracks do not truncate the video.
- `POST /v1/video/edit` — requires the same bearer token and accepts multipart fields:
  - `video`: source video, up to 120 MiB; optional `overlay_clip` is up to 60 MiB and optional `audio_track` is up to 30 MiB; the complete multipart request is capped at 192 MiB.
  - `operation`: `text_remove`, `text_replace`, `light_fix`, `restore`, `enhance`, or `upscale`.
  - `start_ms` and `end_ms`: selected edit range. Clips are limited to 10 minutes, 2560 pixels per edge and 4.2 megapixels per frame.
  - `anchor_ms` and `replacement_text`: tracking anchor and replacement text (up to 160 characters). Text remove/replace requires the anchor inside the selected range and a reviewed PNG `mask` up to 15 MiB.
  - Android client call timeout: 20 min; downloaded video response cap: 500 MiB.

Supported video operations also include:
- `speed_ramp`: eases between start/end playback speeds of 0.5×–2× over the selected range; source audio remains synchronized.
- `audio_replace`: replaces the soundtrack for the entire video; preserves the source picture stream, trims or repeats the selected audio to match duration, and limits audio upload to 30 MiB.
- `pip_overlay`: composites a second video over the selected range, in one of four corners and at 15%–45% frame width. Overlay audio is ignored; base-video audio is preserved. Overlay upload is limited to 60 MiB.
- PiP dimensions use ffprobe display-matrix and legacy `rotate` tag metadata. The full request limit is 192 MiB to bound the combined video/audio/overlay form data.

## Privacy and operational notes

- This uses the user's own Google account and Colab allocation; Aura does not provide or pay for a shared GPU.
- The tunnel is public-addressable but the API requires the random bearer token. Treat both URL and token as secrets.
- The URL and token are stored as AES-256-GCM authenticated ciphertext in app-private SharedPreferences, using a non-exportable Android Keystore key. Existing AndroidX EncryptedSharedPreferences values are migrated before first use; the legacy file is removed only after the encrypted replacement and migration marker are durably committed. Disconnect removes both the saved URL and token. See [Credential storage](CREDENTIAL_STORAGE.md) for the migration and recovery contract.
- Images are processed in runtime memory and are not written to Google Drive by this notebook. Colab itself is a third-party environment; only send images you choose to process there.
- Colab sessions can be quota-limited or disconnected. The tunnel and token are temporary and must be regenerated after a restart.
- SDXL model use remains subject to its model card and license: https://huggingface.co/diffusers/stable-diffusion-xl-1.0-inpainting-0.1


## Colab runtime compatibility note

The setup cell intentionally preserves Colab's preinstalled PyTorch, CUDA, NumPy, OpenCV, Pillow, FastAPI and Starlette packages. It installs only the pinned Diffusers/Transformers/Accelerate/Safetensors layer, verifies Cloudflared using Python's `hashlib` (not a shell `sha256sum` pipeline), and checks that the existing runtime imports correctly. Do not pin NumPy to 1.26.4 on current Colab images: the runtime may contain NumPy 2.x wheels, and downgrading it can cause binary ABI errors in compiled packages. Real-ESRGAN/BasicSR installation is disabled by default because BasicSR 1.4.2 may fail during wheel metadata/build on current Colab and can introduce NumPy compatibility problems. OpenCV-based restore/enhance remains available; dedicated 2x Real-ESRGAN upscale reports unavailable unless a compatible optional installation is provided.


## Startup and media validation hardening

The API starts before SDXL warm-up. Startup waits for an authenticated local /health response with a bounded retry loop, then starts the model loader in a background thread. The Cloudflare process output is drained by a dedicated reader thread and a queue; the deadline-controlled startup loop never calls blocking readline() directly. A tunnel URL is printed only after the API is confirmed ready and Cloudflare publishes a URL. Model readiness remains a separate /health field.

For /v1/video/edit, the PNG mask header is inspected before decompression. The mask is rejected if it exceeds 2560 pixels on either edge or 4.2 megapixels, and its dimensions must exactly match the decoded video frame size. Only after those checks is the mask converted to grayscale.
