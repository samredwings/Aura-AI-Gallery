# Google Colab GPU Bridge

Aura AI Gallery includes an optional, user-owned Google Colab GPU bridge for devices that cannot run large image models locally. The Realme C71 profile keeps Qwen chat and LaMa removal on-device; the Colab runtime hosts SDXL inpainting.

## First-time setup

1. Open **Aura Agent → Google Colab GPU → Open Google Colab Notebook**.
2. In Colab, select **Runtime → Change runtime type → GPU** and save.
3. Run the setup cell. It installs the API dependencies and checks that a CUDA GPU is available.
4. Run the server cell. It downloads/loads the SDXL Inpainting pipeline on the first edit request and starts a temporary Cloudflare quick tunnel.
5. Copy `AURA_COLAB_URL` and `AURA_COLAB_TOKEN` from the cell output into Aura. Tap **Connect**.
6. Keep the Colab runtime alive while using it. Stop the runtime when finished; this revokes the temporary tunnel and token.

The notebook is at `tools/colab/aura_colab_bridge.ipynb` and can be opened directly with Google Colab from the repository.

## Current bridge scope

The bridge has a working notebook endpoint and an Android transport client. The transport client is unit-tested independently of a live Colab session; it is not yet wired into the editor's image/mask workflow. The current scope is:

- A per-session random bearer token generated inside the user's own Colab runtime.
- An HTTPS-only tunnel URL and authenticated `/health` handshake.
- Encrypted Android storage for the user's bridge URL and token.
- A Colab `/v1/edit` multipart endpoint accepting an RGB image, a white-on-black mask, and a text prompt, returning a PNG from `diffusers/stable-diffusion-xl-1.0-inpainting-0.1`.
- Request bounds for prompt length, image size, steps, guidance and strength.

The Android client now implements the authenticated multipart `POST /v1/edit` request, validates source and mask image bytes, enforces a 15 MiB limit for each upload, bounds the response to 40 MiB, applies connection/read timeouts, and validates that the response is a supported image. Its unit tests cover multipart construction, successful image responses, authentication and validation errors, other HTTP failures, and invalid response bytes.

The editor does **not yet call this client**: the connection card still reports that image upload is unavailable. The remaining integration work is to pass the selected image and reviewed mask from the editor to `executeInpaint`, then present the returned image as a preview/new version without overwriting the original.

## API contract

- `GET /health` — requires `Authorization: Bearer <token>`; returns `status`, `model`, `model_loaded`, and `gpu`.
- `POST /v1/edit` — the Android client requires the same bearer token and sends multipart fields:
  - `image`: original image file
  - `mask`: white editable region on black protected region
  - `prompt`: positive edit instruction
  - Optional `negative_prompt`, `steps` (10–35), `guidance_scale` (1–15), `strength` (0.1–1), `seed` (-1 for random)
  - Android client defaults: 25 steps, guidance scale 7.5 and strength 0.95.
  - Android client limits: 15 MiB per uploaded image/mask, 40 MiB response, 20 s connect timeout and 120 s read timeout.
  - Accepted response content types: PNG, JPEG or `application/octet-stream`; the returned bytes must still have a valid PNG/JPEG signature.

## Privacy and operational notes

- This uses the user's own Google account and Colab allocation; Aura does not provide or pay for a shared GPU.
- The tunnel is public-addressable but the API requires the random bearer token. Treat both URL and token as secrets.
- The token is stored using AndroidX EncryptedSharedPreferences. Disconnect removes the saved URL and token.
- Images are processed in runtime memory and are not written to Google Drive by this notebook. Colab itself is a third-party environment; only send images you choose to process there.
- Colab sessions can be quota-limited or disconnected. The tunnel and token are temporary and must be regenerated after a restart.
- SDXL model use remains subject to its model card and license: https://huggingface.co/diffusers/stable-diffusion-xl-1.0-inpainting-0.1
