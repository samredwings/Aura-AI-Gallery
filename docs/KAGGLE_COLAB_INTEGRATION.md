# Kaggle assets in the Aura Colab workflow

Kaggle is an **experiment-input source** for versioned datasets and model artifacts. It is not an inference endpoint, a persistent Android backend, or a storage queue for gallery media. The Colab bridge remains a user-owned GPU development and acceptance environment.

## Optional setup

Install the optional dependency in a Colab/local experiment environment only after checking that the active runtime is compatible:

```bash
python -m pip install "kagglehub==1.0.4"
```

The helper does not install or upgrade packages, Torch, CUDA, NumPy, OpenCV, or the Android application. The Kaggle dependency is not part of the app runtime.

## Authentication

Set `KAGGLE_API_TOKEN` in the environment or add a Colab Secret with the exact name `KAGGLE_API_TOKEN`. The helper prefers the environment variable and temporarily scopes a Colab-secret value to the download call. It does not write a Kaggle token file, log token material, or add a credential to the repository.

`required_auth=True` means only that a credential must be present. It does **not** establish dataset/model licence permission, terms-of-use compliance, or user consent. Review those independently before using an artifact. Public artifacts may be downloaded with `required_auth=False`.

## Versioned downloads

Dataset handles must include an explicit version, for example `owner/dataset/versions/12`. Model handles must include the framework variation and numeric version, for example `google/bert/tensorFlow2/answer-equivalence-bem/1@.`

```python
from tools.colab import download_dataset, download_model

images = download_dataset(
    "owner/dataset/versions/12",
    "/content/aura-experiments/datasets",
    required_auth=True,
)
weights = download_model(
    "owner/model/framework/variation/3",
    "/content/aura-experiments/models",
    required_auth=True,
)
```

The helpers accept an optional relative `path` for a file within the artifact and `force_download=True` to request a fresh download. Path traversal is rejected. Download failures are reported without echoing provider exception text, local paths, or secrets.

## Provenance and boundaries

Each output directory receives an atomically replaced `.aura-kaggle-manifest.json` containing the artifact kind, exact versioned handle, selected path, local result path, retrieval time, and whether authentication was required. The helper deliberately records `sha256: null` and `checksum_status: "not_computed"`; it does not claim that downloaded bytes were hashed. A future promotion step may calculate and verify hashes when the exact artifact bytes, licence, and promotion policy are known.

Do not put user photos or videos on Kaggle. Do not reuse the Kaggle token as an Android credential, Colab bridge token, or server-side provider secret. The helper downloads experiment inputs only: inference and user-media operations stay in their separately owned systems.

## Offline tests

Run the contract tests without Kaggle credentials or network access:

```bash
python3 -m unittest -v tools.test_kaggle_assets`
```
