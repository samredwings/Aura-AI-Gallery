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
        self.assertIn("cancel-in-progress: true", text)

    def test_android_instrumentation_matrix_covers_api_33_34_and_36(self):
        text = (ROOT / ".github/workflows/android.yml").read_text(encoding="utf-8")
        self.assertRegex(
            text,
            r"matrix:\\s*\\n\\s*api-level:\\s*\\[33, 34, 36\\]",
        )

    def test_release_write_permission_is_job_scoped(self):
        text = (ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
        self.assertIn("permissions:\n  contents: read", text)
        self.assertRegex(text, r"jobs:\s*\n  release:[\s\S]*?permissions:\s*\n      contents: write")

    def test_debug_and_release_variants_share_configured_stable_signing_identity(self):
        gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        debug_block = gradle.split("        debug {", 1)[1].split("        release {", 1)[0]
        self.assertIn("if (releaseSigningConfigured)", debug_block)
        self.assertIn('signingConfig = signingConfigs.getByName("release")', debug_block)

        workflow = (ROOT / ".github/workflows/android.yml").read_text(encoding="utf-8")
        signing_step = workflow.index("Configure stable signing identity for debug and release artifacts")
        build_step = workflow.index("Compile, lint, and test")
        self.assertLess(signing_step, build_step)
        self.assertIn("AURA_RELEASE_KEYSTORE_BASE64", workflow)
        self.assertIn("AURA_RELEASE_STORE_PASSWORD", workflow)
        self.assertIn('AURA_RELEASE_STORE_FILE=%s', workflow)
        self.assertIn('>> "$GITHUB_ENV"', workflow)
        self.assertIn('rm -f "$RUNNER_TEMP/aura-gallery-signing.p12"', workflow)


    def test_android_and_tag_release_validate_the_documented_certificate_fingerprint(self):
        expected = "95:8E:D0:7D:76:91:B4:04:8A:96:FB:A6:F3:EA:44:B9:2F:F2:9C:68:A8:F6:1B:78:05:14:A5:85:48:4E:57:DA"
        android = (ROOT / ".github/workflows/android.yml").read_text(encoding="utf-8")
        release = (ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
        verifier = (ROOT / "tools/verify-signing-identity.sh").read_text(encoding="utf-8")
        self.assertIn("tools/verify-signing-identity.sh", android)
        self.assertIn("tools/verify-signing-identity.sh", release)
        self.assertIn(expected.replace(":", ""), verifier)

    def test_private_signing_key_formats_are_ignored_by_git(self):
        ignore = (ROOT / ".gitignore").read_text(encoding="utf-8").splitlines()
        for pattern in ("*.jks", "*.keystore", "*.p12", "*.pfx", "*.pem", "*.key"):
            self.assertIn(pattern, ignore)

if __name__ == "__main__":
    unittest.main()
