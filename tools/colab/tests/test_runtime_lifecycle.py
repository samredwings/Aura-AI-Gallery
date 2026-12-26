#!/usr/bin/env python3
"""Executable lifecycle tests for Aura's modular Colab runtime using fake processes."""
import contextlib
import importlib.util
import io
import sys
import time
import types
import unittest
from pathlib import Path
from unittest.mock import patch


RUNTIME_PATH = Path(__file__).parents[1] / "aura_bridge" / "runtime.py"


class FakeResponse:
    status = 200

    def __enter__(self):
        return self

    def __exit__(self, *_args):
        return False


class FakeServer:
    def __init__(self, _config):
        self.should_exit = False
        self.force_exit = False
        self.started = False

    def run(self):
        self.started = True
        while not self.should_exit and not self.force_exit:
            time.sleep(0.005)


class FakeProcess:
    def __init__(self, output_line="cloudflared tunnel https://aura-test.trycloudflare.com\n"):
        self.stdout = io.StringIO(output_line)
        self.returncode = None
        self.terminated = False
        self.killed = False

    def poll(self):
        return self.returncode

    def terminate(self):
        self.terminated = True
        self.returncode = 0

    def kill(self):
        self.killed = True
        self.returncode = -9

    def wait(self, timeout=None):
        if self.returncode is None:
            raise RuntimeError("Fake process did not exit")
        return self.returncode


def load_runtime_module():
    module_name = "aura_runtime_lifecycle_contract"
    fake_uvicorn = types.SimpleNamespace(
        Config=lambda *args, **kwargs: object(),
        Server=FakeServer,
    )
    with patch.dict(sys.modules, {"uvicorn": fake_uvicorn}):
        spec = importlib.util.spec_from_file_location(module_name, RUNTIME_PATH)
        module = importlib.util.module_from_spec(spec)
        sys.modules[module_name] = module
        spec.loader.exec_module(module)
    return module


class RuntimeLifecycleTest(unittest.TestCase):
    def setUp(self):
        self.runtime = load_runtime_module()
        self.process = FakeProcess()
        self.server = None

    def _start(self, loader):
        def create_server(_config):
            self.server = FakeServer(_config)
            return self.server

        output = io.StringIO()
        with (
            patch.object(self.runtime.uvicorn, "Server", side_effect=create_server),
            patch.object(self.runtime.urllib.request, "urlopen", return_value=FakeResponse()),
            patch.object(self.runtime.subprocess, "Popen", return_value=self.process),
            contextlib.redirect_stdout(output),
        ):
            handle = self.runtime.start_bridge(
                app=object(),
                bridge_token="test-token",
                model_state=self.model_state,
                load_pipeline=loader,
            )
        return handle, output.getvalue()

    def test_startup_publishes_url_and_shutdown_is_idempotent(self):
        self.model_state = {"status": "not_started", "error": None}
        loaded = []
        handle, output = self._start(lambda: loaded.append(True))

        deadline = time.monotonic() + 1
        while self.model_state["status"] in {"not_started", "loading"} and time.monotonic() < deadline:
            time.sleep(0.005)

        self.assertIn("AURA_COLAB_URL=https://aura-test.trycloudflare.com", output)
        self.assertIn("AURA_COLAB_TOKEN=test-token", output)
        self.assertEqual("ready", self.model_state["status"])
        self.assertEqual([True], loaded)
        self.assertIsNotNone(self.server)
        deadline = time.monotonic() + 1
        while not self.server.started and time.monotonic() < deadline:
            time.sleep(0.005)
        self.assertTrue(self.server.started)

        handle.shutdown()
        handle.shutdown()

        self.assertTrue(self.process.terminated)
        self.assertTrue(self.server.should_exit)

    def test_model_warmup_failure_is_redacted_and_does_not_break_api_startup(self):
        self.model_state = {"status": "not_started", "error": None}

        def fail_model_load():
            raise RuntimeError("private-token-value /home/user/model-cache")

        handle, output = self._start(fail_model_load)
        deadline = time.monotonic() + 1
        while self.model_state["status"] in {"not_started", "loading"} and time.monotonic() < deadline:
            time.sleep(0.005)

        self.assertIn("AURA_API_STATUS=ready", output)
        self.assertEqual("error", self.model_state["status"])
        self.assertEqual(
            "Model warm-up failed. Inspect the private Colab runtime logs for details.",
            self.model_state["error"],
        )
        self.assertNotIn("private-token-value", self.model_state["error"])
        handle.shutdown()

    def test_tunnel_startup_failure_stops_the_api_server(self):
        self.model_state = {"status": "not_started", "error": None}
        self.process.stdout = io.StringIO("no public URL was emitted\n")
        self.process.returncode = 1
        with (
            patch.object(self.runtime.uvicorn, "Server", side_effect=lambda _config: self._make_server()),
            patch.object(self.runtime.urllib.request, "urlopen", return_value=FakeResponse()),
            patch.object(self.runtime.subprocess, "Popen", return_value=self.process),
        ):
            with self.assertRaisesRegex(RuntimeError, "Cloudflare tunnel exited"):
                self.runtime.start_bridge(
                    app=object(),
                    bridge_token="test-token",
                    model_state=self.model_state,
                    load_pipeline=lambda: None,
                )
        self.assertIsNotNone(self.server)
        self.assertTrue(self.server.should_exit)

    def _make_server(self):
        self.server = FakeServer(object())
        return self.server


if __name__ == "__main__":
    unittest.main()
