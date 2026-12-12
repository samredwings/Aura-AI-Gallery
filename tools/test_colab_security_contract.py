#!/usr/bin/env python3
"""Static contract tests for pinned Colab dependencies and pre-multipart request security."""
import ast
import json
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
NOTEBOOK = ROOT / "tools/colab/aura_colab_bridge.ipynb"


class ColabSecurityContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        cls.cells = ["".join(cell.get("source", [])) for cell in cls.notebook["cells"]]
        cls.setup = cls.cells[1]
        cls.server = next(cell for cell in cls.cells if "def require_token(" in cell)

    def test_core_python_dependencies_are_exactly_pinned(self):
        pip_line = next(line for line in self.setup.splitlines() if line.startswith("%pip"))
        expected = (
            "fastapi==0.115.12", "uvicorn==0.34.2", "python-multipart==0.0.20",
            "diffusers==0.32.2", "transformers==4.49.0", "accelerate==1.5.2",
            "safetensors==0.5.3", "pillow==11.1.0", "numpy==1.26.4",
            "opencv-python-headless==4.11.0.86",
        )
        for requirement in expected:
            self.assertIn(requirement, pip_line)
        self.assertNotIn("--upgrade", pip_line)

    def test_cloudflared_release_and_linux_amd64_checksum_are_pinned(self):
        self.assertIn('CLOUDFLARED_VERSION="2026.12.0"', self.setup)
        self.assertIn("55a73f40dfac9bee4a3bde83d8e8ff9364ba35816c4921adca949dc4fb9ba3ef", self.setup)
        self.assertIn("sha256sum --check", self.setup)
        self.assertNotIn("releases/latest/download/cloudflared-linux-amd64", self.setup)

    def test_upload_middleware_authenticates_before_multipart_parsing(self):
        tree = ast.parse(self.server)
        middleware = next(node for node in tree.body if isinstance(node, ast.AsyncFunctionDef) and node.name == "authenticate_and_limit_uploads")
        names = [node.id for node in ast.walk(middleware) if isinstance(node, ast.Name)]
        self.assertIn("require_token", names)
        self.assertIn("call_next", names)
        positions = {node.name: node.lineno for node in tree.body if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef))}
        self.assertLess(positions["authenticate_and_limit_uploads"], positions["edit"])
        self.assertLess(positions["authenticate_and_limit_uploads"], positions["edit_video"])
        self.assertIn("MAX_IMAGE_REQUEST_BYTES = 32 * 1024 * 1024", self.server)
        self.assertIn("MAX_VIDEO_REQUEST_BYTES = 140 * 1024 * 1024", self.server)
        self.assertIn("Content-Length is required", self.server)


if __name__ == "__main__":
    unittest.main()
