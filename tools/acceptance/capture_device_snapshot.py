#!/usr/bin/env python3
"""Capture non-secret physical-device context and memory/thermal diagnostics.

Run once immediately before and once immediately after the gallery benchmark.
The script deliberately omits the ADB serial from output to avoid disclosing a
unique device identifier in evidence shared outside the operator's machine.
"""
from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

PACKAGE_DEFAULT = "ai.sakana.aura.gallery"
VARIANTS = {"debug", "release-unsigned", "release-signed"}
STAGES = {"start", "trial-1", "trial-2", "trial-3", "end"}
THERMAL_STATUS = {
    0: "NONE", 1: "LIGHT", 2: "MODERATE", 3: "SEVERE",
    4: "CRITICAL", 5: "EMERGENCY", 6: "SHUTDOWN",
}


def run_adb(serial: str, *args: str) -> str:
    result = subprocess.run(
        ["adb", "-s", serial, *args], text=True, capture_output=True, check=False
    )
    if result.returncode:
        detail = (result.stderr or result.stdout).strip()
        raise RuntimeError(f"adb {' '.join(args)} failed ({result.returncode}): {detail}")
    return result.stdout.strip()


def select_device(serial_arg: str | None) -> str:
    result = subprocess.run(["adb", "devices"], text=True, capture_output=True, check=False)
    if result.returncode:
        raise RuntimeError(f"adb devices failed: {result.stderr.strip()}")
    ready = [line.split()[0] for line in result.stdout.splitlines()[1:]
             if len(line.split()) >= 2 and line.split()[1] == "device"]
    if serial_arg:
        if serial_arg not in ready:
            raise RuntimeError("the selected ANDROID_SERIAL is not in the ready-device list")
        return serial_arg
    if len(ready) != 1:
        raise RuntimeError(f"expected exactly one ready device or --serial; found {len(ready)}")
    return ready[0]


def parse_meminfo(text: str) -> dict[str, int | None]:
    def value(label: str) -> int | None:
        match = re.search(rf"^\s*{re.escape(label)}:\s*([0-9,]+)\s*kB", text, re.I | re.M)
        return int(match.group(1).replace(",", "")) if match else None

    return {
        "java_heap_kb": value("Java Heap"),
        "native_heap_kb": value("Native Heap"),
        "pss_kb": value("TOTAL PSS"),
    }


def parse_total_ram_mb(text: str) -> int | None:
    match = re.search(r"^MemTotal:\s*(\d+)\s*kB", text, re.M)
    return round(int(match.group(1)) / 1024) if match else None


def parse_thermal_status(text: str) -> str:
    # Android builds vary in the dump label; prefer the service's current status,
    # then accept mStatus only when the dump has no explicit status line.
    match = re.search(r"^\s*(?:Current )?Thermal Status\s*[:=]\s*(\d+)\b", text, re.I | re.M)
    if not match:
        match = re.search(r"^\s*mStatus\s*[:=]\s*(\d+)\b", text, re.I | re.M)
    if not match:
        return "UNKNOWN"
    value = int(match.group(1))
    return THERMAL_STATUS.get(value, f"UNKNOWN_{value}")


def capture(args: argparse.Namespace) -> dict:
    serial = select_device(args.serial)
    state = run_adb(serial, "get-state")
    if state != "device":
        raise RuntimeError("selected Android device is not ready")

    qemu = run_adb(serial, "shell", "getprop", "ro.kernel.qemu").strip()
    if qemu not in {"0", "1"}:
        raise RuntimeError(f"could not classify physical/emulator device (ro.kernel.qemu={qemu!r})")
    physical = qemu == "0"
    if not physical and args.require_physical:
        raise RuntimeError("PERF/MEM acceptance evidence must come from a physical device")

    manufacturer = run_adb(serial, "shell", "getprop", "ro.product.manufacturer")
    model = run_adb(serial, "shell", "getprop", "ro.product.model")
    android_version = run_adb(serial, "shell", "getprop", "ro.build.version.release")
    api_level = int(run_adb(serial, "shell", "getprop", "ro.build.version.sdk"))
    mem_total = run_adb(serial, "shell", "cat", "/proc/meminfo")
    meminfo = run_adb(serial, "shell", "dumpsys", "meminfo", args.package)
    thermal = run_adb(serial, "shell", "dumpsys", "thermalservice")
    display = run_adb(serial, "shell", "dumpsys", "display")
    wm_size = run_adb(serial, "shell", "wm", "size")
    wm_density = run_adb(serial, "shell", "wm", "density")

    out_dir = Path(args.output_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    prefix = out_dir / f"{args.gate_id.lower()}-{args.stage}"
    raw_files = {
        "meminfo": f"{prefix.name}-meminfo.txt",
        "thermal": f"{prefix.name}-thermalservice.txt",
        "display": f"{prefix.name}-display.txt",
    }
    (out_dir / raw_files["meminfo"]).write_text(meminfo + "\n", encoding="utf-8")
    (out_dir / raw_files["thermal"]).write_text(thermal + "\n", encoding="utf-8")
    (out_dir / raw_files["display"]).write_text(display + "\n", encoding="utf-8")

    snapshot = {
        "gate_id": args.gate_id,
        "stage": args.stage,
        "timestamp_utc": datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z"),
        "app_sha": args.app_sha,
        "build_variant": args.build_variant,
        "package": args.package,
        "device": {
            "manufacturer": manufacturer,
            "model": model,
            "android_version": android_version,
            "android_api": api_level,
            "physical": physical,
            "ram_mb": parse_total_ram_mb(mem_total),
            "thermal_status": parse_thermal_status(thermal),
            "wm_size": wm_size,
            "wm_density": wm_density,
        },
        "memory": parse_meminfo(meminfo),
        "raw_artifacts": raw_files,
        "notes": "ADB serial intentionally omitted; thermal/display raw dumps may require manual interpretation.",
    }
    output = out_dir / f"{prefix.name}.json"
    output.write_text(json.dumps(snapshot, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    return {"output": str(output), "snapshot": snapshot}


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--app-sha", required=True)
    parser.add_argument("--build-variant", required=True, choices=sorted(VARIANTS))
    parser.add_argument("--stage", required=True, choices=sorted(STAGES))
    parser.add_argument("--gate-id", default="PERF-01")
    parser.add_argument("--package", default=PACKAGE_DEFAULT)
    parser.add_argument("--output-dir", default="build/acceptance")
    parser.add_argument("--serial", default=None, help="ADB serial; omitted when exactly one device is ready")
    parser.add_argument("--require-physical", action="store_true", default=True)
    parser.add_argument("--allow-emulator", action="store_false", dest="require_physical")
    args = parser.parse_args(argv)
    if not re.fullmatch(r"[0-9a-f]{40}", args.app_sha):
        parser.error("--app-sha must be the full 40-character lowercase commit SHA")
    if not re.fullmatch(r"[A-Z]+-[0-9]{2}", args.gate_id):
        parser.error("--gate-id must look like PERF-01 or MEM-02")
    try:
        result = capture(args)
    except (OSError, RuntimeError, ValueError) as exc:
        print(f"device snapshot failed: {exc}", file=sys.stderr)
        return 2
    print(json.dumps({"output": result["output"], "device": result["snapshot"]["device"],
                      "memory": result["snapshot"]["memory"]}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
