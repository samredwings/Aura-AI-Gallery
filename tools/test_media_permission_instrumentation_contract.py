#!/usr/bin/env python3
"""Regression tests for host-driven Android media permission instrumentation."""
from __future__ import annotations

import json
import os
import subprocess
import tempfile
import unittest
import zipfile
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
installed_path = Path(os.environ["AURA_FAKE_ADB_INSTALLED"])
api_level = int(os.environ["AURA_FAKE_API_LEVEL"])
state = set(json.loads(state_path.read_text()) if state_path.exists() else [])
installed = set(json.loads(installed_path.read_text()) if installed_path.exists() else [])
with log_path.open("a", encoding="utf-8") as stream:
    stream.write(json.dumps(args) + "\n")

if args[:1] == ["install"]:
    apk_path = Path(args[-1])
    if not apk_path.is_file():
        raise SystemExit(26)
    if "androidTest" in apk_path.parts and "-t" not in args:
        raise SystemExit(27)
    installed.add(str(apk_path))
    installed_path.write_text(json.dumps(sorted(installed)), encoding="utf-8")
    print("Success")
elif args[:3] == ["shell", "getprop", "ro.build.version.sdk"]:
    print(api_level)
elif args[:3] == ["shell", "am", "get-current-user"]:
    print("0")
elif args[:4] == ["shell", "pm", "list", "instrumentation"]:
    has_app = any(path.endswith("/app-debug.apk") or path.endswith("/app-universal-debug.apk") for path in installed)
    has_test = any("/androidTest/" in path and path.endswith(".apk") for path in installed)
    if has_app and has_test:
        print(
            "instrumentation:ai.sakana.aura.gallery.test/"
            "androidx.test.runner.AndroidJUnitRunner (target=ai.sakana.aura.gallery)"
        )
elif args[:3] in (["shell", "pm", "grant"], ["shell", "pm", "revoke"]):
    action = args[2]
    tail = args[3:]
    if tail[:2] != ["--user", "0"]:
        print(f"permission command did not target the active user: {tail}", file=sys.stderr)
        raise SystemExit(29)
    package_name = tail[2]
    permission = tail[3]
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
    if os.environ.get("AURA_FAKE_INSTRUMENT_OUTPUT_FAILURE") == "1":
        print("Error: Invalid userId -2")
        raise SystemExit(0)
    if args[3:5] != ["--user", "0"]:
        raise SystemExit(29)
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
    if os.environ.get("AURA_FAKE_JUNIT_FAILURE") == "1":
        print("INSTRUMENTATION_STATUS_CODE: -2")
        print("Tests run: 1, Failures: 1")
    else:
        print("INSTRUMENTATION_STATUS_CODE: 0")
        print("OK (1 test)")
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
        room_step = room_step.split("Remove temporary signing keystore", 1)[0]
        self.assertIn("AURA_TEST_API_LEVEL: \"35\"", room_step)
        self.assertIn("bash tools/run-android-instrumentation-with-diagnostics.sh", room_step)
        self.assertIn("Upload API 35 Room and media permission diagnostics", room_step)
        upload_step = room_step.split("Upload API 35 Room and media permission diagnostics", 1)[1]
        self.assertIn("if: always()", upload_step)
        self.assertIn("app/build/ci-instrumentation-diagnostics/", upload_step)

    def test_debug_apk_artifacts_are_uploaded_before_the_emulator_gate(self):
        source = WORKFLOW.read_text(encoding="utf-8")
        preserve = source.index("Preserve and verify universal debug APK")
        universal_upload = source.index("Upload universal debug APK artifact")
        arm64_build = source.index("Build arm64-only debug APK for physical devices")
        arm64_upload = source.index("Upload arm64 debug APK artifact")
        emulator = source.index("Run Room migration tests on Android emulator")

        self.assertLess(preserve, universal_upload)
        self.assertLess(universal_upload, emulator)
        self.assertLess(arm64_build, emulator)
        self.assertLess(arm64_upload, emulator)
        self.assertNotIn("Verify preserved universal debug APK exists", source)

        universal_block = source[universal_upload:arm64_build]
        arm64_block = source[arm64_build:emulator]
        self.assertIn("retention-days: 14", universal_block)
        self.assertIn("retention-days: 14", arm64_block)

    def test_controller_targets_permission_changes_to_active_user_and_requires_junit_success(self):
        source = CONTROLLER.read_text(encoding="utf-8")
        self.assertIn('pm grant --user "$ANDROID_USER_ID"', source)
        self.assertIn('pm revoke --user "$ANDROID_USER_ID"', source)
        self.assertIn("OK (1 test)", source)

    def test_controller_reinstalls_app_and_test_runner_before_instrumentation(self):
        source = CONTROLLER.read_text(encoding="utf-8")
        app_install = source.index('"$ADB_BIN" install -r "$APP_DEBUG_APK"')
        test_install = source.index('"$ADB_BIN" install -r -t "$ANDROID_TEST_APK"')
        discovery = source.index('"$ADB_BIN" shell pm list instrumentation')
        self.assertLess(app_install, test_install)
        self.assertLess(test_install, discovery)
        self.assertIn("app-universal-debug.apk", source)
        self.assertIn("find \"$PROJECT_DIR/app/build/outputs/apk/androidTest\"", source)

    def test_controller_falls_back_to_standard_debug_apk_when_universal_copy_is_absent(self):
        with tempfile.TemporaryDirectory() as temporary:
            temp = Path(temporary)
            project_dir = temp / "project"
            app_apk = project_dir / "app/build/outputs/apk/debug/app-debug.apk"
            test_apk = project_dir / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
            app_apk.parent.mkdir(parents=True)
            test_apk.parent.mkdir(parents=True)
            with zipfile.ZipFile(app_apk, "w") as archive:
                archive.writestr("AndroidManifest.xml", b"standard debug manifest")
            with zipfile.ZipFile(test_apk, "w") as archive:
                archive.writestr("AndroidManifest.xml", b"instrumentation manifest")

            fake_adb = temp / "adb"
            fake_adb.write_text(FAKE_ADB, encoding="utf-8")
            fake_adb.chmod(0o755)
            log_path = temp / "adb.jsonl"
            environment = os.environ.copy()
            environment.update({
                "AURA_ANDROID_PROJECT_DIR": str(project_dir),
                "AURA_ADB_BIN": str(fake_adb),
                "AURA_APP_PACKAGE": "ai.sakana.aura.gallery",
                "AURA_TEST_API_LEVEL": "33",
                "AURA_FAKE_API_LEVEL": "33",
                "AURA_FAKE_ADB_LOG": str(log_path),
                "AURA_FAKE_ADB_STATE": str(temp / "state.json"),
                "AURA_FAKE_ADB_INSTALLED": str(temp / "installed.json"),
            })
            environment.pop("AURA_APP_DEBUG_APK", None)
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
            commands = [json.loads(line) for line in log_path.read_text(encoding="utf-8").splitlines()]
            app_install = next(command for command in commands if command[:1] == ["install"])
            self.assertEqual(app_install[-1], str(app_apk))

            # ActivityManager has emitted "Invalid userId -2" while adb still
            # returned zero. The controller must reject this false-success output.
            environment["AURA_FAKE_INSTRUMENT_OUTPUT_FAILURE"] = "1"
            environment["AURA_FAKE_ADB_LOG"] = str(temp / "adb-failure.jsonl")
            failed = subprocess.run(
                ["bash", str(CONTROLLER)],
                cwd=ROOT,
                env=environment,
                capture_output=True,
                text=True,
                check=False,
            )
            self.assertNotEqual(failed.returncode, 0)
            self.assertIn("did not complete one passing JUnit test", failed.stderr)

            environment.pop("AURA_FAKE_INSTRUMENT_OUTPUT_FAILURE", None)
            environment["AURA_FAKE_JUNIT_FAILURE"] = "1"
            environment["AURA_FAKE_ADB_LOG"] = str(temp / "adb-junit-failure.jsonl")
            junit_failed = subprocess.run(
                ["bash", str(CONTROLLER)],
                cwd=ROOT,
                env=environment,
                capture_output=True,
                text=True,
                check=False,
            )
            self.assertNotEqual(junit_failed.returncode, 0)
            self.assertIn("failing test", junit_failed.stderr)

    def test_controller_drives_denied_partial_full_and_selected_states_outside_test_process(self):
        for api_level, expected_access in (
            (33, ["DENIED", "PARTIAL", "FULL", "PARTIAL", "DENIED", "DENIED"]),
            (34, ["DENIED", "PARTIAL", "FULL", "PARTIAL", "DENIED", "PARTIAL", "DENIED"]),
        ):
            with self.subTest(api_level=api_level), tempfile.TemporaryDirectory() as temporary:
                temp = Path(temporary)
                project_dir = temp / "project"
                app_apk = project_dir / "app/build/outputs/apk/universal-debug/app-universal-debug.apk"
                test_apk = project_dir / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
                app_apk.parent.mkdir(parents=True)
                test_apk.parent.mkdir(parents=True)
                with zipfile.ZipFile(app_apk, "w") as archive:
                    archive.writestr("AndroidManifest.xml", b"fake manifest")
                with zipfile.ZipFile(test_apk, "w") as archive:
                    archive.writestr("AndroidManifest.xml", b"fake instrumentation manifest")

                fake_adb = temp / "adb"
                fake_adb.write_text(FAKE_ADB, encoding="utf-8")
                fake_adb.chmod(0o755)
                log_path = temp / "adb.jsonl"
                state_path = temp / "state.json"
                installed_path = temp / "installed.json"
                environment = os.environ.copy()
                environment.update(
                    {
                        "AURA_ANDROID_PROJECT_DIR": str(project_dir),
                        "AURA_ADB_BIN": str(fake_adb),
                        "AURA_APP_PACKAGE": "ai.sakana.aura.gallery",
                        "AURA_TEST_API_LEVEL": str(api_level),
                        "AURA_FAKE_API_LEVEL": str(api_level),
                        "AURA_FAKE_ADB_LOG": str(log_path),
                        "AURA_FAKE_ADB_STATE": str(state_path),
                        "AURA_FAKE_ADB_INSTALLED": str(installed_path),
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
                installs = [command for command in commands if command[:1] == ["install"]]
                self.assertEqual(len(installs), 2)
                self.assertEqual(installs[0][-1], str(app_apk))
                self.assertEqual(installs[1][-1], str(test_apk))
                self.assertIn("-t", installs[1])
                runner_discovery_index = commands.index(["shell", "pm", "list", "instrumentation"])
                self.assertLess(commands.index(installs[0]), runner_discovery_index)
                self.assertLess(commands.index(installs[1]), runner_discovery_index)

                self.assertIn(["shell", "am", "get-current-user"], commands)
                permission_changes = [
                    command for command in commands
                    if command[:3] in (["shell", "pm", "grant"], ["shell", "pm", "revoke"])
                ]
                self.assertTrue(permission_changes)
                for command in permission_changes:
                    self.assertEqual(command[3:5], ["--user", "0"])
                instrumentation = [
                    command for command in commands
                    if command[:3] == ["shell", "am", "instrument"]
                ]
                self.assertEqual(len(instrumentation), len(expected_access))
                for command in instrumentation:
                    self.assertEqual(command[3:5], ["--user", "0"])
                    for index, value in enumerate(command):
                        if value == "-e":
                            self.assertTrue(command[index + 2], "empty instrumentation extras must be omitted")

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
