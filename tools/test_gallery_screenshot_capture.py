#!/usr/bin/env python3
"""Regression tests for deterministic Android emulator screenshot capture."""
import importlib.util
import os
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "tools" / "capture-gallery-screenshots.py"
SPEC = importlib.util.spec_from_file_location("gallery_screenshot_capture", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
SPEC.loader.exec_module(MODULE)


class GalleryScreenshotCaptureTest(unittest.TestCase):
    def test_parse_adb_devices_ignores_offline_and_unauthorized_devices(self):
        output = """List of devices attached
emulator-5554 device product:sdk_gphone64_x86_64
emulator-5556 offline
R5CT123 unauthorized
"""
        self.assertEqual(MODULE.parse_adb_devices(output), ["emulator-5554"])

    def test_adb_commands_use_the_selected_emulator_serial(self):
        with patch.dict(os.environ, {"AURA_ADB_SERIAL": "emulator-5554"}):
            with patch.object(MODULE, "command") as run:
                MODULE.adb("get-state", capture=True, timeout=12)
        run.assert_called_once_with(
            ["adb", "-s", "emulator-5554", "get-state"],
            check=True,
            capture=True,
            timeout=12,
        )

    def test_screenshot_workflow_builds_only_emulator_abi(self):
        workflow = (ROOT / ".github" / "workflows" / "gallery-screenshots.yml").read_text()
        self.assertIn("-PauraAbiFilters=x86_64 :app:assembleDebug", workflow)
        self.assertIn("timeout-minutes: 45", workflow)


if __name__ == "__main__":
    unittest.main()
