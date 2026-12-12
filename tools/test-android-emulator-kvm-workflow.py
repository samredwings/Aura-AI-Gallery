#!/usr/bin/env python3
"""Guard against silently running the Android API matrix without KVM access."""
import re
from pathlib import Path

workflow = Path(__file__).resolve().parents[1] / ".github/workflows/android.yml"
text = workflow.read_text(encoding="utf-8")
marker = "  android-api-matrix:\n"
if marker not in text:
    raise SystemExit("FAIL: android-api-matrix job is missing")
matrix = text.split(marker, 1)[1]
matrix = re.split(r"\n  [A-Za-z0-9_-]+:\n", matrix, maxsplit=1)[0]

kvm_step = "      - name: Enable KVM group permissions\n"
emulator_step = "      - name: Run instrumentation suite on Android API ${{ matrix.api-level }}\n"
if kvm_step not in matrix:
    raise SystemExit("FAIL: API matrix must enable /dev/kvm permissions before starting the emulator")
if emulator_step not in matrix:
    raise SystemExit("FAIL: API matrix instrumentation emulator step is missing")
if matrix.index(kvm_step) > matrix.index(emulator_step):
    raise SystemExit("FAIL: KVM permissions must be applied before the Android API matrix emulator starts")

required = (
    'GROUP="kvm", MODE="0666"',
    "sudo udevadm control --reload-rules",
    "sudo udevadm trigger --name-match=kvm",
)
for fragment in required:
    if fragment not in matrix:
        raise SystemExit(f"FAIL: KVM setup is missing required operation: {fragment}")

print("PASS: Android API matrix enables KVM before launching instrumentation emulators")

# Both emulator jobs must cap the AVD userdata partition. The runner's default 7.3 GB
# allocation exceeded the available 3.3 GB in the failed API 35 boot on 10 Dec 2026.
emulator_steps = (
    "      - name: Run Room migration tests on Android emulator\n",
    "      - name: Run instrumentation suite on Android API ${{ matrix.api-level }}\n",
)
for marker in emulator_steps:
    if marker not in text:
        raise SystemExit(f"FAIL: expected emulator step is missing: {marker.strip()}")
    body = text.split(marker, 1)[1].split("\n      - name:", 1)[0]
    if not re.search(r"(?m)^\s+disk-size:\s*2048M\s*$", body):
        raise SystemExit(f"FAIL: emulator step must set disk-size: 2048M: {marker.strip()}")

emulator_refs = re.findall(
    r"(?m)^\s+uses: reactivecircus/android-emulator-runner@([^\s]+)\s*$",
    text,
)
if len(emulator_refs) != 2 or any(not re.fullmatch(r"[0-9a-f]{40}", ref) for ref in emulator_refs):
    raise SystemExit("FAIL: expected exactly two immutable SHA-pinned emulator-runner steps")
