#!/usr/bin/env python3
"""Offline tests for the release signing certificate fingerprint gate."""
from __future__ import annotations

import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "tools" / "verify-signing-identity.sh"
EXPECTED = "958ED07D7691B4048A96FBA6F3EA44B92FF29C68A8F61B780514A585484E57DA"


class SigningIdentityVerifierTests(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        self.root = Path(self.temp_dir.name)
        self.bin_dir = self.root / "bin"
        self.bin_dir.mkdir()
        self.keystore = self.root / "aura-release.p12"
        self.keystore.write_bytes(b"non-empty fixture; fake keytool reads the supplied output")
        keytool = self.bin_dir / "keytool"
        keytool.write_text(
            "#!/usr/bin/env bash\n"
            "set -euo pipefail\n"
            "if [[ \"\u0024{FAKE_KEYTOOL_FAIL:-0}\" == \"1\" ]]; then exit 9; fi\n"
            "printf 'Certificate fingerprints:\\n SHA256: %s\\n' "
            "\"\u0024{FAKE_FINGERPRINT:-958ED07D7691B4048A96FBA6F3EA44B92FF29C68A8F61B780514A585484E57DA}\"\n",
            encoding="utf-8",
        )
        keytool.chmod(0o755)

    def tearDown(self):
        self.temp_dir.cleanup()

    def run_verifier(self, fingerprint: str = EXPECTED, *, keytool_fails: bool = False):
        env = os.environ.copy()
        env["PATH"] = f"{self.bin_dir}{os.pathsep}{env.get('PATH', '')}"
        env["FAKE_FINGERPRINT"] = fingerprint
        env["FAKE_KEYTOOL_FAIL"] = "1" if keytool_fails else "0"
        return subprocess.run(
            ["bash", str(SCRIPT), str(self.keystore), "PKCS12", "aura-gallery", "private-test-password"],
            text=True,
            capture_output=True,
            check=False,
            env=env,
        )

    def test_documented_certificate_is_accepted(self):
        result = self.run_verifier()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(EXPECTED, result.stdout)

    def test_wrong_certificate_is_rejected(self):
        wrong = "A" * 64
        result = self.run_verifier(wrong)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("fingerprint mismatch", result.stderr)
        self.assertIn(wrong, result.stderr)

    def test_malformed_certificate_fingerprint_is_rejected(self):
        result = self.run_verifier("not-a-fingerprint")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("valid SHA-256", result.stderr)

    def test_keytool_failure_is_sanitized(self):
        result = self.run_verifier(keytool_fails=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Could not inspect", result.stderr)
        self.assertNotIn("private-test-password", result.stdout + result.stderr)

    def test_missing_keystore_is_rejected(self):
        self.keystore.unlink()
        result = self.run_verifier()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("missing or empty", result.stderr)

    def test_missing_arguments_are_rejected(self):
        result = subprocess.run(
            ["bash", str(SCRIPT)],
            text=True,
            capture_output=True,
            check=False,
        )
        self.assertEqual(result.returncode, 2)
        self.assertIn("Usage:", result.stderr)


if __name__ == "__main__":
    unittest.main()
