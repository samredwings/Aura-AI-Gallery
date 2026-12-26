#!/usr/bin/env python3
"""Regression tests for host-driven Android media permission instrumentation."""
from __future__ import annotations

import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CONTROLLER = ROOT / "tools/run-media-permission-instrumentation.sh"
INSTRUMENTATION_TEST = ROOT / (
    "app/src/androidTest/java/ai/sakana/aura/gallery/platform/"
    "MediaPermissionRuntimeInstrumentationTest.kt"
)
DIAGNOSTICS_RUNNER = ROOT / "tools/run-android-instrumentation-with-diagnostics.sh"
WORKFLOW = ROOT / ".github/workflows/android.yml"


FAKE_ADB = r"""#!/usr/bin/env python3
import json
import os
import sys
from pathlib import Path

args = sys.argv[1:]
log_path = Path(os.environ["AURA_FAKE_ADB_LOG"])
state_path = Path(os.environ["AURA_FAKE_ADB_STATE"])
api_level = int(os.environ["AURA_FAKE_API_LEVEL"])
state = set(json.loads(state_path.read_text()) if state_path.exists() else [])
with log_path.open("a", encoding="utf-8") as stream:
    stream.write(json.dumps(args) + "\n")

if args[:3] == ["shell", "getprop", "ro.build.version.sdk"]:
    print(api_level)
elif args[:4] == ["shell", "pm", "list", "instrumentation"]:
    print(
        "instrumentation:ai.sakana.aura.gallery.test/"
        "androidx.test.runner.AndroidJUnitRunner (target=ai.sakana.aura.gallery)"
    )
elif args[:3] in (["shell", "pm", "grant"], ["shell", "pm", "revoke"]):
    action = args[2]
    package_name = args[3]
    permission = args[4]
    if package_name != "ai.sakana.aura.gallery":
        raise SystemExit(20)
    if permission.endswith("READ_MEDIA_VISUAL_USER_SELECTED") and api_level < 34:
        raise SystemExit(21)
    if action == "grant":
        state.add(permission)
    else:
        state.discard(permission)
    state_path.write_text(json.dumps(sorted(state)), encoding="utf-8")
elif args[:3] == ["shell", "am", "instrument"]:
    extras = {}
    tail = args[3:]
    index = 0
    while index < len(tail):
        if tail[index] == "-e" and index + 2 < len(tail):
            extras[tail[index + 1]] = tail[index + 2]
            index += 3
        else:
            index += 1

    actual = {permission.rsplit(".", 1)[-1] for permission in state}
    expected = {
        item for item in extras.get("expectedGrantedPermissions", "").split(",") if item
    }
    if actual != expected:
        print(f"grant snapshot mismatch: actual={sorted(actual)} expected={sorted(expected)}", file=sys.stderr)
        raise SystemExit(22)
    if not extras.get("expectedAccess"):
        raise SystemExit(23)
    if not any(str(value).endswith("/androidx.test.runner.AndroidJUnitRunner") for value in tail):
        raise SystemExit(24)
    print("INSTRUMENTATION_STATUS_CODE: 0")
    print("INSTRUMENTATION_CODE: -1")
else:
    print(f"unexpected fake adb arguments: {args}", file=sys.stderr)
    raise SystemExit(25)
"""


class MediaPermissionInstrumentationContractTest(unittest.TestCase):
    def test_instrumentation_test_is_read_only(self):
        source = INSTRUMENTATION_TEST.read_text(encoding="utf-8")
        for forbidden in ("executeShellCommand", "pm grant", "pm revoke", "@Before", "@After"):
            self.assertNotIn(forbidden, source)
        self.assertIn("InstrumentationRegistry.getArguments()", source)
        self.assertIn("context.checkSelfPermission(permission)", source)
        self.assertIn("hostConfiguredGrantStateMatchesPolicy", source)

    def test_diagnostics_runner_invokes_host_controller_only_after_gradle_passes(self):
        source = DIAGNOSTICS_RUNNER.read_text(encoding="utf-8")
        self.assertIn("run-media-permission-instrumentation.sh", source)
        self.assertIn("gradle_status", source)
        self.assertIn("media-permission-instrumentation.log", source)
        gradle_guard = source.index('if [[ "$gradle_status" -eq 0 ]]')
        controller_call = source.index('bash "$SCRIPT_DIR/run-media-permission-instrumentation.sh"')
        self.assertLess(gradle_guard, controller_call)
        self.assertIn('permission_status = int(sys.argv[4])', source)

    def test_primary_emulator_job_uses_diagnostics_wrapper_and_uploads_on_failure(self):
        source = WORKFLOW.read_text(encoding="utf-8")
        room_step = source.split("Run Room migration tests on Android emulator", 1)[1]
        room_step = room_step.split("Verify preserved universal debug APK exists", 1)[0]
        self.assertIn("AURA_TEST_API_LEVEL: \"35\"", room_step)
        self.assertIn("bash tools/run-android-instrumentation-with-diagnostics.sh", room_step)
        self.assertIn("Upload API 35 Room and media permission diagnostics", room_step)
        upload_step = room_step.split("Upload API 35 Room and media permission diagnostics", 1)[1]
        self.assertIn("if: always()", upload_step)
        self.assertIn("app/build/ci-instrumentation-diagnostics/", upload_step)

    def test_controller_drives_denied_partial_full_and_selected_states_outside_test_process(self):
        for api_level, expected_access in (
            (33, ["DENIED", "PARTIAL", "FULL", "PARTIAL", "DENIED", "DENIED"]),
            (34, ["DENIED", "PARTIAL", "FULL", "PARTIAL", "DENIED", "PARTIAL", "DENIED"]),
        ):
            with self.subTest(api_level=api_level), tempfile.TemporaryDirectory() as temporary:
                temp = Path(temporary)
                fake_adb = temp / "adb"
                fake_adb.write_text(FAKE_ADB, encoding="utf-8")
                fake_adb.chmod(0o755)
                log_path = temp / "adb.jsonl"
                state_path = temp / "state.json"
                environment = os.environ.copy()
                environment.update(
                    {
                        "AURA_ADB_BIN": str(fake_adb),
                        "AURA_APP_PACKAGE": "ai.sakana.aura.gallery",
                        "AURA_TEST_API_LEVEL": str(api_level),
                        "AURA_FAKE_API_LEVEL": str(api_level),
                        "AURA_FAKE_ADB_LOG": str(log_path),
                        "AURA_FAKE_ADB_STATE": str(state_path),
                    }
                )
                completed = subprocess.run(
                    ["bash", str(CONTROLLER)],
                    cwd=ROOT,
                    env=environment,
                    capture_output=True,
                    text=True,
                    check=False,
                )
                self.assertEqual(
                    completed.returncode,
                    0,
                    msg=f"stdout:\n{completed.stdout}\nstderr:\n{completed.stderr}",
                )
                self.assertIn("PASS: host-driven media permission states verified", completed.stdout)

                commands = [json.loads(line) for line in log_path.read_text(encoding="utf-8").splitlines()]
                instrumentation = [
                    command for command in commands
                    if command[:3] == ["shell", "am", "instrument"]
                ]
                self.assertEqual(len(instrumentation), len(expected_access))

                observed_access = []
                for command in instrumentation:
                    tail = command[3:]
                    extras = {}
                    index = 0
                    while index < len(tail):
                        if tail[index] == "-e" and index + 2 < len(tail):
                            extras[tail[index + 1]] = tail[index + 2]
                            index += 3
                        else:
                            index += 1
                    observed_access.append(extras["expectedAccess"])
                self.assertEqual(observed_access, expected_access)
                self.assertEqual(json.loads(state_path.read_text(encoding="utf-8")), [])


if __name__ == "__main__":
    unittest.main()
