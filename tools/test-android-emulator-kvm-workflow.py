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
