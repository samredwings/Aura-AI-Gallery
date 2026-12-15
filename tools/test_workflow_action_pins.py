#!/usr/bin/env python3
"""Ensure all third-party workflow actions are pinned to immutable commit SHAs."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


class WorkflowActionPinTest(unittest.TestCase):
    def test_android_and_release_workflows_pin_action_refs(self):
        for path in sorted((ROOT / ".github/workflows").glob("*.yml")):
            for line_number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                if "uses:" not in line:
                    continue
                match = re.search(r"uses:\s*([^\s]+)", line)
                if not match:
                    continue
                action_ref = match.group(1)
                if action_ref.startswith("./") or "@" not in action_ref:
                    continue
                ref = action_ref.rsplit("@", 1)[1]
                self.assertRegex(
                    ref,
                    r"^[0-9a-f]{40}$",
                    f"{path.relative_to(ROOT)}:{line_number} is not pinned: {action_ref}",
                )

    def test_android_verification_concurrency_is_scoped_to_ref(self):
        text = (ROOT / ".github/workflows/android.yml").read_text(encoding="utf-8")
        self.assertIn("group: ${{ github.workflow }}-${{ github.ref }}", text)
        self.assertIn("cancel-in-progress: false", text)

    def test_release_write_permission_is_job_scoped(self):
        text = (ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
        self.assertIn("permissions:\n  contents: read", text)
        self.assertRegex(text, r"jobs:\s*\n  release:[\s\S]*?permissions:\s*\n      contents: write")


if __name__ == "__main__":
    unittest.main()
