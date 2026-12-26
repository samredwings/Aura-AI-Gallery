#!/usr/bin/env python3
"""Static contract tests for the current Colab notebook and upload boundary."""
import ast
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
NOTEBOOK = ROOT / "tools/colab/aura_colab_bridge.ipynb"


class ColabSecurityContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        cls.code_cells = [
            "".join(cell.get("source", []))
            for cell in cls.notebook["cells"]
            if cell.get("cell_type") == "code"
        ]
        cls.setup = cls.code_cells[0]
        cls.bootstrap = cls.code_cells[1]
        bridge_dir = ROOT / "tools/colab/aura_bridge"
        cls.api = (bridge_dir / "api.py").read_text(encoding="utf-8")
        cls.media = (bridge_dir / "media.py").read_text(encoding="utf-8")
        cls.video_helpers = (bridge_dir / "video_helpers.py").read_text(encoding="utf-8")
        cls.runtime = (bridge_dir / "runtime.py").read_text(encoding="utf-8")
        cls.server = "\n".join([cls.api, cls.media, cls.video_helpers, cls.runtime])


    def test_modular_bridge_sources_have_valid_python_syntax(self):
        for name, source in (
            ("api.py", self.api),
            ("media.py", self.media),
            ("video_helpers.py", self.video_helpers),
            ("runtime.py", self.runtime),
        ):
            with self.subTest(module=name):
                compile(source, name, "exec")

        self.assertNotIn("@app.post", self.video_helpers)

    def test_notebook_code_cells_have_valid_python_syntax(self):
        self.assertTrue(self.code_cells)
        for index, source in enumerate(self.code_cells):
            python_source = "\n".join(
                line for line in source.splitlines()
                if not line.lstrip().startswith(("%", "!"))
            )
            compile(python_source, f"notebook-cell-{index}", "exec")

    def test_colab_installed_dependency_contract_is_current(self):
        pip_line = next(line for line in self.setup.splitlines() if line.startswith("%pip"))
        requirements = dict(re.findall(r"([A-Za-z0-9_.-]+)==([^\s]+)", pip_line))
        self.assertEqual(requirements, {
            "diffusers": "0.32.2",
            "transformers": "4.49.0",
            "accelerate": "1.5.2",
            "safetensors": "0.5.3",
        })
        protected = {
            "torch", "torchvision", "numpy", "opencv-python-headless", "pillow",
            "fastapi", "starlette", "uvicorn", "python-multipart",
        }
        self.assertTrue(protected.isdisjoint(requirements), requirements)
        self.assertNotIn("--upgrade", pip_line)
        self.assertIn("import torch, cv2, numpy as np", self.setup)
        self.assertIn("from PIL import Image", self.setup)

    def test_colab_preinstalled_api_packages_are_import_checked(self):
        self.assertIn("import fastapi, starlette, uvicorn", self.setup)
        self.assertIn("import multipart", self.setup)

    def test_numpy_repair_can_discover_installed_version_without_import(self):
        self.assertIn("from importlib.metadata import version", self.setup)
        self.assertIn("print(version('numpy'))", self.setup)

    def test_cloudflared_release_and_python_checksum_are_pinned(self):
        self.assertIn('CLOUDFLARED_VERSION = "2026.12.0"', self.setup)
        self.assertIn(
            "55a73f40dfac9bee4a3bde83d8e8ff9364ba35816c4921adca949dc4fb9ba3ef",
            self.setup,
        )
        self.assertIn("hashlib.sha256(cloudflared_bytes).hexdigest()", self.setup)
        self.assertNotIn("sha256sum --check", self.setup)
        self.assertNotIn("releases/latest/download/cloudflared-linux-amd64", self.setup)

    def test_upload_middleware_authenticates_before_multipart_parsing(self):
        tree = ast.parse(self.server)
        middleware = next(
            node for node in tree.body
            if isinstance(node, ast.AsyncFunctionDef)
            and node.name == "authenticate_and_limit_uploads"
        )
        names = {node.id for node in ast.walk(middleware) if isinstance(node, ast.Name)}
        self.assertIn("require_token", names)
        self.assertIn("call_next", names)
        positions = {
            node.name: node.lineno for node in tree.body
            if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef))
        }
        self.assertLess(positions["authenticate_and_limit_uploads"], positions["edit"])
        self.assertLess(positions["authenticate_and_limit_uploads"], positions["edit_video"])
        self.assertIn("MAX_IMAGE_REQUEST_BYTES = 32 * 1024 * 1024", self.server)
        self.assertIn("MAX_VIDEO_REQUEST_BYTES = 192 * 1024 * 1024", self.server)
        self.assertIn("Content-Length is required", self.server)

    def test_video_mask_format_is_strictly_png(self):
        self.assertIn("if mask_source.format != 'PNG':", self.server)

    def test_video_mux_failure_never_silently_drops_source_audio(self):
        self.assertRegex(self.api, r"@app\.post\('/v1/video/edit'\)\s+def edit_video\(")
        video_edit = self.server[self.server.index("def edit_video("):]
        mux_start = video_edit.index("mux = subprocess.run([")
        mux_end = video_edit.index("if mux.returncode", mux_start)
        mux_command = video_edit[mux_start:mux_end]
        self.assertIn("Could not mux processed video with its source audio", video_edit)
        self.assertNotIn("else silent_path", video_edit)
        self.assertNotIn("'-shortest'", mux_command)

    def test_full_resolution_inpaint_only_replaces_pixels_covered_by_the_reviewed_mask(self):
        self.assertIn("prepare_inpaint_region(init_image, mask_image)", self.server)
        self.assertIn(
            "restore_inpaint_region(init_image, mask_image, generated_crop, crop_bounds)",
            self.server,
        )
        self.assertIn("Image.composite(generated_crop, original_crop.convert('RGB'), crop_mask)", self.media)
        self.assertIn("result.save(output, format='PNG', optimize=True)", self.server)
        self.assertIn("return StreamingResponse(output, media_type='image/png'", self.server)
        self.assertIn("Lossless result exceeds the 40 MiB response limit", self.server)
        self.assertNotIn("result.save(output, format='JPEG'", self.server)

    def test_video_mask_limits_and_exact_dimensions_are_checked_before_decode(self):
        video_edit = self.server[self.server.index("def edit_video("):]
        self.assertIn("mask_source.size", video_edit)
        self.assertIn("mask_width * mask_height > 4_194_304", video_edit)
        self.assertIn("mask_dimensions != (width, height)", video_edit)
        self.assertLess(
            video_edit.index("mask_dimensions != (width, height)"),
            video_edit.index("mask_source.convert('L')"),
        )

    def test_api_readiness_does_not_wait_for_model_warmup_or_block_on_tunnel_output(self):
        startup = self.runtime
        self.assertIn("api_thread.start()", startup)
        self.assertIn("urllib.request.urlopen(health_request, timeout=2)", startup)
        self.assertIn("threading.Thread(target=warm_model", startup)
        self.assertIn("tunnel_lines.get(timeout=", startup)
        self.assertIn("def collect_tunnel_output():", startup)
        self.assertNotIn("time.sleep(2)", startup)
        self.assertNotIn("line = tunnel.stdout.readline()", startup)
        self.assertLess(startup.index("api_thread.start()"), startup.index("model_thread.start()"))


    def test_runtime_and_ffmpeg_errors_do_not_leak_provider_details_or_local_paths(self):
        forbidden = (
            "VIDEO_UPSCALER_ERROR = str(upscale_error)",
            "last_api_error = str(error)",
            "model_state['error'] = str(error)",
            "str(error)[:220]",
            "pip_error or 'FFmpeg did not create an output file'",
            "audio_error or 'FFmpeg did not create an output file'",
            "speed_error or 'FFmpeg did not create an output file'",
            "mux_error or 'ffmpeg did not create an output file'",
        )
        for fragment in forbidden:
            with self.subTest(fragment=fragment):
                self.assertNotIn(fragment, self.server)
        self.assertIn("Model warm-up failed. Inspect the private Colab runtime logs for details.", self.server)
        self.assertIn("Video processing failed. Check the selected media and retry.", self.server)
        self.assertIn("Could not mux processed video with its source audio.", self.server)


    def test_video_capture_writer_and_mask_are_closed_by_outer_request_finalizer(self):
        tree = ast.parse(self.api)
        edit_video = next(
            node for node in tree.body
            if isinstance(node, ast.FunctionDef) and node.name == "edit_video"
        )
        outer_try = next(
            node for node in edit_video.body
            if isinstance(node, ast.Try) and node.handlers and node.finalbody
        )
        cleanup = "\n".join(
            ast.get_source_segment(self.server, node) or ""
            for node in outer_try.finalbody
        )
        self.assertIn("capture.release()", cleanup)
        self.assertIn("writer.release()", cleanup)
        self.assertIn("mask_image.close()", cleanup)
        self.assertIn("capture = None", self.server)
        self.assertIn("writer = None", self.server)

    def test_runtime_cell_reruns_stop_owned_processes_and_bound_tunnel_output(self):
        startup = self.runtime
        bootstrap = self.bootstrap
        self.assertIn('previous_runtime = globals().get("AURA_BRIDGE_RUNTIME")', bootstrap)
        self.assertIn("previous_runtime.shutdown(require_model_stopped=True)", bootstrap)
        self.assertIn('AURA_BRIDGE_SOURCE_REVISION = "73cf555a2560468bdc2f356ebfe90c5f2aec2231"', bootstrap)
        self.assertIn("raw.githubusercontent.com", bootstrap)
        self.assertIn("aura_runtime.start_bridge(", bootstrap)
        self.assertIn("aura_api.app", bootstrap)
        self.assertIn("aura_api.BRIDGE_TOKEN", bootstrap)
        self.assertIn("aura_api.model_state", bootstrap)
        self.assertIn("aura_api.load_pipeline", bootstrap)
        self.assertNotIn("previous_shutdown", startup)
        self.assertIn("uvicorn.Server(", startup)
        self.assertIn("api_server.should_exit = True", startup)
        self.assertIn("process.terminate()", startup)
        self.assertIn("process.kill()", startup)
        self.assertIn("model_thread.join(timeout=1)", startup)
        self.assertIn("queue.Queue(maxsize=200)", startup)
        self.assertIn("output_line[:2048]", startup)
        self.assertIn("shutdown_runtime()", startup)
        self.assertNotIn("uvicorn.run(app,", startup)
        self.assertNotIn("line = tunnel.stdout.readline()", startup)




if __name__ == "__main__":
    unittest.main()
