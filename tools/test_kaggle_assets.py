import json
import os
import sys
import tempfile
import types
import unittest
from pathlib import Path
from unittest.mock import patch

from tools.colab.kaggle_assets import (
    KaggleAssetError,
    download_dataset,
    download_model,
)


class FakeKaggleHub(types.SimpleNamespace):
    def __init__(self):
        super().__init__()
        self.calls = []
        self.secret_seen = None
        self.dataset_download = self._dataset_download
        self.model_download = self._model_download

    def _dataset_download(self, handle, **kwargs):
        return self._download("dataset", handle, **kwargs)

    def _model_download(self, handle, **kwargs):
        return self._download("model", handle, **kwargs)

    def _download(self, kind, handle, **kwargs):
        self.secret_seen = os.environ.get("KAGGLE_API_TOKEN")
        self.calls.append((kind, handle, kwargs))
        output = Path(kwargs["output_dir"])
        output.mkdir(parents=True, exist_ok=True)
        artifact = output / ("weights.bin" if kind == "model" else "dataset.csv")
        artifact.write_bytes(b"test artifact")
        return str(artifact)


class KaggleAssetDownloadTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.output = Path(self.temporary.name) / "assets"
        self.client = FakeKaggleHub()
        self.module_patch = patch.dict(sys.modules, {"kagglehub": self.client})
        self.module_patch.start()

    def tearDown(self):
        self.module_patch.stop()
        self.temporary.cleanup()

    def test_dataset_download_requires_explicit_version_and_records_provenance(self):
        result = download_dataset(
            "owner/dataset/versions/7",
            self.output,
            path="images/train.csv",
            secret_getter=lambda name: "colab-secret",
        )
        self.assertTrue(result.is_file())
        kind, handle, kwargs = self.client.calls[0]
        self.assertEqual((kind, handle), ("dataset", "owner/dataset/versions/7"))
        self.assertEqual(kwargs["path"], "images/train.csv")
        self.assertEqual(kwargs["output_dir"], str(self.output.resolve()))
        self.assertEqual(kwargs["force_download"], False)
        self.assertEqual(self.client.secret_seen, "colab-secret")
        manifest = json.loads((self.output / ".aura-kaggle-manifest.json").read_text())
        record = manifest["artifacts"][0]
        self.assertEqual(record["handle"], handle)
        self.assertEqual(record["checksum_status"], "not_computed")
        self.assertIsNone(record["sha256"])
        self.assertNotIn("secret", json.dumps(manifest).lower())

    def test_model_download_uses_model_endpoint_and_forwards_force_download(self):
        result = download_model(
            "google/bert/tensorFlow2/answer-equivalence-bem/1",
            self.output,
            force_download=True,
            secret_getter=lambda name: "token",
        )
        self.assertTrue(result.is_file())
        kind, handle, kwargs = self.client.calls[0]
        self.assertEqual(kind, "model")
        self.assertEqual(handle, "google/bert/tensorFlow2/answer-equivalence-bem/1")
        self.assertTrue(kwargs["force_download"])

    def test_unversioned_or_malformed_handles_fail_before_network(self):
        invalid = [
            "owner/dataset",
            "owner/dataset/versions/0",
            "https://kaggle.com/datasets/owner/dataset",
        ]
        for handle in invalid:
            with self.subTest(handle=handle), self.assertRaises(KaggleAssetError):
                download_dataset(handle, self.output, secret_getter=lambda name: "token")
        self.assertEqual(self.client.calls, [])

    def test_model_handle_requires_numeric_variation_version(self):
        with self.assertRaises(KaggleAssetError):
            download_model("owner/model/framework/variation/latest", self.output, secret_getter=lambda name: "token")
        self.assertEqual(self.client.calls, [])

    def test_environment_token_takes_precedence_over_colab_secret(self):
        with patch.dict(os.environ, {"KAGGLE_API_TOKEN": "environment-token"}):
            result = download_dataset(
                "owner/dataset/versions/2", self.output,
                secret_getter=lambda name: self.fail("Secret lookup should not run"),
            )
            self.assertTrue(result.exists())
            self.assertEqual(self.client.secret_seen, "environment-token")
            self.assertEqual(os.environ["KAGGLE_API_TOKEN"], "environment-token")

    def test_colab_secret_is_scoped_and_environment_is_restored(self):
        with patch.dict(os.environ, {}, clear=True):
            result = download_dataset(
                "owner/dataset/versions/2", self.output,
                secret_getter=lambda name: "temporary-colab-token",
            )
            self.assertTrue(result.exists())
            self.assertEqual(self.client.secret_seen, "temporary-colab-token")
            self.assertNotIn("KAGGLE_API_TOKEN", os.environ)

    def test_required_auth_fails_before_import_or_download_when_secret_missing(self):
        with patch.dict(os.environ, {}, clear=True):
            with self.assertRaisesRegex(KaggleAssetError, "authentication is required"):
                download_dataset("owner/dataset/versions/2", self.output, secret_getter=lambda name: None)
        self.assertEqual(self.client.calls, [])

    def test_secret_lookup_errors_are_sanitized_and_not_chained(self):
        def failed_lookup(name):
            raise RuntimeError("private-token-value")

        with patch.dict(os.environ, {}, clear=True):
            with self.assertRaises(KaggleAssetError) as captured:
                download_dataset("owner/dataset/versions/2", self.output, secret_getter=failed_lookup)
        self.assertNotIn("private-token-value", str(captured.exception))
        self.assertIsNone(captured.exception.__cause__)
        self.assertTrue(captured.exception.__suppress_context__)

    def test_provider_errors_are_sanitized(self):
        def failed_download(handle, **kwargs):
            raise RuntimeError("failed with secret private-token-value at /home/user/private")

        self.client.dataset_download = failed_download
        with self.assertRaises(KaggleAssetError) as captured:
            download_dataset("owner/dataset/versions/2", self.output, secret_getter=lambda name: "private-token-value")
        self.assertNotIn("private-token-value", str(captured.exception))
        self.assertNotIn("/home/user/private", str(captured.exception))
        self.assertIsNone(captured.exception.__cause__)

    def test_public_download_can_skip_a_required_token(self):
        with patch.dict(os.environ, {}, clear=True):
            result = download_dataset(
                "owner/dataset/versions/2", self.output,
                required_auth=False,
                secret_getter=lambda name: self.fail("Secret lookup should not run"),
            )
        self.assertTrue(result.exists())
        self.assertIsNone(self.client.secret_seen)

    def test_relative_asset_path_cannot_escape_the_artifact(self):
        for path in ("../outside.txt", ".", "C:\\outside.txt"):
            with self.subTest(path=path), self.assertRaises(KaggleAssetError):
                download_dataset(
                    "owner/dataset/versions/2", self.output, path=path,
                    secret_getter=lambda name: "token",
                )
        self.assertEqual(self.client.calls, [])

    def test_download_result_must_remain_inside_selected_output_directory(self):
        outside = Path(self.temporary.name) / "outside.bin"
        outside.write_bytes(b"outside")
        self.client.dataset_download = lambda handle, **kwargs: str(outside)
        with self.assertRaises(KaggleAssetError):
            download_dataset(
                "owner/dataset/versions/2", self.output,
                secret_getter=lambda name: "token",
            )

    def test_manifest_updates_atomically_without_claiming_unverified_hashes(self):
        download_dataset("owner/dataset/versions/2", self.output, secret_getter=lambda name: "token")
        download_dataset("owner/dataset/versions/3", self.output, secret_getter=lambda name: "token")
        manifest = self.output / ".aura-kaggle-manifest.json"
        parsed = json.loads(manifest.read_text(encoding="utf-8"))
        self.assertEqual(len(parsed["artifacts"]), 2)
        self.assertFalse(list(self.output.glob("*.tmp")))
        for record in parsed["artifacts"]:
            self.assertIsNone(record["sha256"])
            self.assertEqual(record["checksum_status"], "not_computed")


if __name__ == "__main__":
    unittest.main()
