"""Optional Colab development and experiment-asset helpers for Aura AI Gallery.

The Colab bridge is a user-owned GPU acceptance environment. Kaggle downloads
are versioned experiment inputs; neither module is a persistent app backend.
"""

from .kaggle_assets import KaggleAssetError, download_dataset, download_model

__all__ = ["KaggleAssetError", "download_dataset", "download_model"]
