"""Versioned Kaggle experiment-asset downloads for Aura's Colab workflow.

This module intentionally handles datasets and model artifacts only. It is not an
inference service, a user-media queue, or an Android-facing backend.
"""
from __future__ import annotations

import importlib
import json
import os
import re
import tempfile
import threading
from contextlib import contextmanager
from datetime import datetime, timezone
from pathlib import Path, PurePosixPath
from typing import Any, Callable, Iterator


class KaggleAssetError(RuntimeError):
    """A safe, user-facing Kaggle asset error without provider exception details."""


_DATASET_HANDLE = re.compile(
    r"^[A-Za-z0-9][A-Za-z0-9_-]*/[A-Za-z0-9][A-Za-z0-9_-]*/versions/[1-9][0-9]*$"
)
_MODEL_HANDLE = re.compile(
    r"^[A-Za-z0-9][A-Za-z0-9_-]*/[A-Za-z0-9][A-Za-z0-9_-]*/"
    r"[A-Za-z0-9][A-Za-z0-9_-]*/[A-Za-z0-9][A-Za-z0-9_-]*/[1-9][0-9]*$"
)
_MANIFEST_NAME = ".aura-kaggle-manifest.json"
_MANIFEST_SCHEMA_VERSION = 1
_TOKEN_NAME = "KAGGLE_API_TOKEN"
_TOKEN_LOCK = threading.RLock()
SecretGetter = Callable[[str], str | None]


def _validate_handle(kind: str, handle: str) -> str:
    if not isinstance(handle, str):
        raise KaggleAssetError("A versioned Kaggle asset handle is required.")
    value = handle.strip()
    matcher = _DATASET_HANDLE if kind == "dataset" else _MODEL_HANDLE
    if not matcher.fullmatch(value):
        if kind == "dataset":
            expected = "owner/dataset/versions/NUMBER"
        else:
            expected = "owner/model/framework/variation/NUMBER"
        raise KaggleAssetError(f"Use an explicit versioned Kaggle {kind} handle ({expected}).")
    return value


def _validate_relative_path(path: str | None) -> str | None:
    if path is None:
        return None
    if not isinstance(path, str) or not path.strip():
        raise KaggleAssetError("The optional Kaggle asset path must be a non-empty relative path.")
    normalized = path.replace("\\", "/")
    candidate = PurePosixPath(normalized)
    if (
        candidate.is_absolute()
        or re.match(r"^[A-Za-z]:", normalized)
        or not candidate.parts
        or any(part in {"", ".", ".."} for part in candidate.parts)
    ):
        raise KaggleAssetError("The optional Kaggle asset path must stay inside the selected artifact.")
    return candidate.as_posix()


def _read_colab_secret(name: str) -> str | None:
    try:
        from google.colab import userdata  # type: ignore[import-not-found]

        value = userdata.get(name)
    except Exception:
        return None
    return value if isinstance(value, str) and value.strip() else None


def _resolve_token(secret_getter: SecretGetter | None) -> str:
    environment_token = os.environ.get(_TOKEN_NAME, "").strip()
    if environment_token:
        return environment_token
    getter = secret_getter or _read_colab_secret
    try:
        secret = getter(_TOKEN_NAME)
    except Exception:
        # Do not chain the Colab Secret exception: provider exceptions can contain values.
        raise KaggleAssetError(
            "Could not read the Kaggle API secret. Set KAGGLE_API_TOKEN in the environment "
            "or add it to Colab Secrets."
        ) from None
    if not isinstance(secret, str) or not secret.strip():
        raise KaggleAssetError(
            "Kaggle authentication is required. Set KAGGLE_API_TOKEN in the environment "
            "or add it to Colab Secrets."
        )
    return secret.strip()


@contextmanager
def _scoped_token(token: str | None) -> Iterator[None]:
    """Expose a Colab secret to kagglehub only for the duration of one download."""
    with _TOKEN_LOCK:
        previous = os.environ.get(_TOKEN_NAME)
        if token:
            os.environ[_TOKEN_NAME] = token
        try:
            yield
        finally:
            if previous is None:
                os.environ.pop(_TOKEN_NAME, None)
            else:
                os.environ[_TOKEN_NAME] = previous


def _load_kagglehub() -> Any:
    try:
        return importlib.import_module("kagglehub")
    except ImportError:
        raise KaggleAssetError(
            'Optional dependency missing. Install the pinned Colab dependency with '
            '`python -m pip install "kagglehub==1.0.4"`.'
        ) from None


def _write_manifest(output_dir: Path, record: dict[str, Any]) -> None:
    manifest_path = output_dir / _MANIFEST_NAME
    if manifest_path.exists():
        try:
            manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
            if (
                not isinstance(manifest, dict)
                or manifest.get("schema_version") != _MANIFEST_SCHEMA_VERSION
                or not isinstance(manifest.get("artifacts"), list)
            ):
                raise ValueError("Unexpected manifest schema")
        except Exception:
            raise KaggleAssetError(
                "The asset downloaded, but Aura could not safely update its existing provenance manifest."
            ) from None
    else:
        manifest = {"schema_version": _MANIFEST_SCHEMA_VERSION, "artifacts": []}

    artifacts = [
        item for item in manifest["artifacts"]
        if not (
            isinstance(item, dict)
            and item.get("kind") == record["kind"]
            and item.get("handle") == record["handle"]
            and item.get("requested_path") == record["requested_path"]
        )
    ]
    artifacts.append(record)
    payload = json.dumps(
        {"schema_version": _MANIFEST_SCHEMA_VERSION, "artifacts": artifacts},
        ensure_ascii=False,
        indent=2,
        sort_keys=True,
    ) + "\n"

    temporary_path: Path | None = None
    try:
        with tempfile.NamedTemporaryFile(
            mode="w",
            encoding="utf-8",
            dir=output_dir,
            prefix=f"{_MANIFEST_NAME}.",
            suffix=".tmp",
            delete=False,
        ) as temporary:
            temporary_path = Path(temporary.name)
            temporary.write(payload)
            temporary.flush()
            os.fsync(temporary.fileno())
        try:
            temporary_path.chmod(0o600)
        except OSError:
            pass
        os.replace(temporary_path, manifest_path)
    except Exception:
        if temporary_path is not None:
            try:
                temporary_path.unlink(missing_ok=True)
            except OSError:
                pass
        raise KaggleAssetError(
            "The asset downloaded, but Aura could not atomically write its provenance manifest."
        ) from None


def _download(
    kind: str,
    handle: str,
    output_dir: str | os.PathLike[str],
    *,
    path: str | None,
    required_auth: bool,
    force_download: bool,
    secret_getter: SecretGetter | None,
) -> Path:
    valid_handle = _validate_handle(kind, handle)
    valid_path = _validate_relative_path(path)
    try:
        destination = Path(output_dir).expanduser().resolve()
        destination.mkdir(parents=True, exist_ok=True)
    except Exception:
        raise KaggleAssetError("Aura could not prepare the selected Kaggle output directory.") from None

    token = _resolve_token(secret_getter) if required_auth else None
    with _scoped_token(token):
        kagglehub = _load_kagglehub()
        downloader = getattr(kagglehub, f"{kind}_download", None)
        if not callable(downloader):
            raise KaggleAssetError(f"The installed kagglehub package does not support {kind} downloads.")
        arguments: dict[str, Any] = {
            "output_dir": str(destination),
            "force_download": bool(force_download),
        }
        if valid_path is not None:
            arguments["path"] = valid_path
        try:
            downloaded = downloader(valid_handle, **arguments)
        except Exception:
            # Provider errors may echo credential material or local paths.
            raise KaggleAssetError(
                "Kaggle asset download failed. Check the versioned handle, access permission, "
                "and Kaggle service status."
            ) from None

    try:
        asset_path = Path(downloaded).expanduser().resolve(strict=True)
        if not asset_path.is_relative_to(destination):
            raise OSError("Download result escaped the selected output directory")
    except Exception:
        raise KaggleAssetError(
            "Kaggle reported a download, but Aura could not verify the resulting local artifact path."
        ) from None

    record = {
        "kind": kind,
        "handle": valid_handle,
        "requested_path": valid_path,
        "artifact_path": str(asset_path),
        "downloaded_at_utc": datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z"),
        "authentication_required": bool(required_auth),
        "sha256": None,
        "checksum_status": "not_computed",
    }
    _write_manifest(destination, record)
    return asset_path


def download_dataset(
    handle: str,
    output_dir: str | os.PathLike[str],
    *,
    path: str | None = None,
    required_auth: bool = True,
    force_download: bool = False,
    secret_getter: SecretGetter | None = None,
) -> Path:
    """Download a pinned Kaggle dataset version and record its provenance."""
    return _download(
        "dataset", handle, output_dir, path=path, required_auth=required_auth,
        force_download=force_download, secret_getter=secret_getter,
    )


def download_model(
    handle: str,
    output_dir: str | os.PathLike[str],
    *,
    path: str | None = None,
    required_auth: bool = True,
    force_download: bool = False,
    secret_getter: SecretGetter | None = None,
) -> Path:
    """Download a pinned Kaggle model variation version and record its provenance."""
    return _download(
        "model", handle, output_dir, path=path, required_auth=required_auth,
        force_download=force_download, secret_getter=secret_getter,
    )
