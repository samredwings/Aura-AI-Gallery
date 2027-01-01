#!/usr/bin/env python3
"""Capture reachable Aura AI Gallery screens on an Android emulator.

Uses synthetic local demo images only; it never reads or uploads a personal library.
Missing destinations are recorded rather than silently omitted.
"""
from __future__ import annotations

import math
import os
import struct
import subprocess
import sys
import time
import zlib
from pathlib import Path
import xml.etree.ElementTree as ET

PACKAGE = "ai.sakana.aura.gallery"
ACTIVITY = f"{PACKAGE}/.MainActivity"
ROOT = Path(os.environ.get("GITHUB_WORKSPACE", Path(__file__).resolve().parents[1]))
OUT = ROOT / "app" / "build" / "gallery-screenshots"
SEED_DIR = Path(os.environ.get("RUNNER_TEMP", "/tmp")) / "aura-gallery-demo-media"


def command(args: list[str], *, check: bool = True, capture: bool = False, timeout: int = 60):
    return subprocess.run(args, check=check, text=True, stdout=subprocess.PIPE if capture else None,
                          stderr=subprocess.PIPE if capture else None, timeout=timeout)


def parse_adb_devices(output: str) -> list[str]:
    """Return online device serials from `adb devices` output."""
    devices = []
    for line in output.splitlines():
        fields = line.strip().split()
        if len(fields) >= 2 and fields[1] == "device" and not fields[0].startswith("List"):
            devices.append(fields[0])
    return devices


def wait_for_emulator(timeout: int = 120) -> str:
    """Wait for exactly one usable emulator and return its explicit serial."""
    preferred = os.environ.get("ANDROID_SERIAL", "").strip()
    deadline = time.monotonic() + timeout
    last_output = ""
    while time.monotonic() < deadline:
        command(["adb", "start-server"], check=False, capture=True, timeout=15)
        try:
            result = command(["adb", "devices"], check=False, capture=True, timeout=15)
            last_output = result.stdout or ""
        except subprocess.TimeoutExpired:
            time.sleep(3)
            continue
        online = parse_adb_devices(last_output)
        if preferred:
            if preferred in online:
                return preferred
        else:
            emulators = [serial for serial in online if serial.startswith("emulator-")]
            if len(emulators) == 1:
                return emulators[0]
            if len(emulators) > 1:
                raise RuntimeError(f"Expected one emulator, found multiple online devices: {emulators}")
        time.sleep(3)
    raise RuntimeError(
        f"No usable Android emulator became available within {timeout}s. "
        f"ANDROID_SERIAL={preferred or '(unset)'}; adb devices output: {last_output.strip() or '(empty)'}"
    )


def adb(*args: str, check: bool = True, capture: bool = False, timeout: int = 60):
    command_args = ["adb"]
    serial = os.environ.get("AURA_ADB_SERIAL", "").strip()
    if serial:
        command_args.extend(["-s", serial])
    command_args.extend(args)
    return command(command_args, check=check, capture=capture, timeout=timeout)


def png_chunk(kind: bytes, payload: bytes) -> bytes:
    return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF)


def make_demo_png(path: Path, variant: int) -> None:
    width, height = 720, 960
    rows = bytearray()
    for y in range(height):
        rows.append(0)
        ny = (y / (height - 1)) * 2.0 - 1.0
        for x in range(width):
            nx = (x / (width - 1)) * 2.0 - 1.0
            cx, cy = (-0.12, -0.06) if variant == 0 else (0.18, 0.12)
            radial = math.sqrt((nx - cx) ** 2 * 0.82 + (ny - cy) ** 2 * 1.18)
            glow = math.exp(-((radial - (0.43 if variant == 0 else 0.58)) / 0.085) ** 2)
            core = math.exp(-(radial / 0.24) ** 2)
            wave = math.exp(-((ny - (0.25 * math.sin(nx * 3.3 + variant))) / 0.035) ** 2)
            vignette = max(0.0, min(1.0, 1.0 - 0.32 * (nx * nx + ny * ny)))
            base = (10 + int(10 * (ny + 1)), 14 + int(10 * (ny + 1)), 24 + int(14 * (ny + 1)))
            aura = (176, 184, 226) if variant == 0 else (144, 190, 232)
            for channel in range(3):
                value = base[channel] + glow * aura[channel] * 0.52 + core * aura[channel] * 0.17 + wave * aura[channel] * 0.16
                rows.append(max(0, min(255, int(value * vignette))))
    raw = b"\x89PNG\r\n\x1a\n"
    raw += png_chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
    raw += png_chunk(b"tEXt", b"Title\x00Aura AI Gallery synthetic preview media")
    raw += png_chunk(b"IDAT", zlib.compress(bytes(rows), 8))
    raw += png_chunk(b"IEND", b"")
    path.write_bytes(raw)


def make_demo_media() -> list[Path]:
    SEED_DIR.mkdir(parents=True, exist_ok=True)
    paths = [SEED_DIR / "Aura-Silver-Aura-01.png", SEED_DIR / "Aura-Icy-Blue-Aura-02.png"]
    for index, path in enumerate(paths):
        make_demo_png(path, index)
    return paths


def dump_ui() -> ET.Element | None:
    adb("shell", "uiautomator", "dump", "--compressed", "/sdcard/aura-window.xml", check=False, timeout=30)
    result = adb("exec-out", "cat", "/sdcard/aura-window.xml", check=False, capture=True, timeout=20)
    if result.returncode != 0 or not result.stdout.strip().startswith("<?xml"):
        return None
    try:
        return ET.fromstring(result.stdout)
    except ET.ParseError:
        return None


def bounds_tuple(value: str | None):
    if not value:
        return None
    try:
        left_top, right_bottom = value.strip("[]").split("][")
        x1, y1 = (int(v) for v in left_top.split(","))
        x2, y2 = (int(v) for v in right_bottom.split(","))
        return (x1, y1, x2, y2) if x2 > x1 and y2 > y1 else None
    except Exception:
        return None


def locate(root: ET.Element, label: str) -> tuple[int, int] | None:
    parent = {child: node for node in root.iter() for child in node}
    wanted = label.casefold().strip()
    candidates = []
    for node in root.iter():
        text = (node.attrib.get("text") or "").strip()
        desc = (node.attrib.get("content-desc") or "").strip()
        exact = text.casefold() == wanted or desc.casefold() == wanted
        if not exact and wanted not in text.casefold() and wanted not in desc.casefold():
            continue
        ancestor = node
        while ancestor is not None and ancestor.attrib.get("clickable") != "true":
            ancestor = parent.get(ancestor)
        target = ancestor if ancestor is not None else node
        bounds = bounds_tuple(target.attrib.get("bounds"))
        if not bounds:
            continue
        x1, y1, x2, y2 = bounds
        area = (x2 - x1) * (y2 - y1)
        candidates.append(((0 if exact else 1, 0 if ancestor is not None else 1, area),
                           ((x1 + x2) // 2, (y1 + y2) // 2)))
    return sorted(candidates, key=lambda item: item[0])[0][1] if candidates else None


def wait_for_label(label: str, timeout: float = 15.0) -> bool:
    deadline = time.time() + timeout
    while time.time() < deadline:
        root = dump_ui()
        if root is not None:
            for node in root.iter():
                text = (node.attrib.get("text") or "").casefold()
                desc = (node.attrib.get("content-desc") or "").casefold()
                if label.casefold() in text or label.casefold() in desc:
                    return True
        time.sleep(1)
    return False


def tap_label(label: str, timeout: float = 12.0, scroll: bool = False) -> bool:
    deadline, scrolls = time.time() + timeout, 0
    while time.time() < deadline:
        root = dump_ui()
        point = locate(root, label) if root is not None else None
        if point:
            adb("shell", "input", "tap", str(point[0]), str(point[1]))
            time.sleep(2)
            return True
        if scroll and scrolls < 4:
            adb("shell", "input", "swipe", "610", "820", "610", "370", "380", check=False)
            scrolls += 1
        time.sleep(0.8)
    return False


def capture(name: str, notes: list[str], expected: str | None = None) -> bool:
    if expected and not wait_for_label(expected, timeout=10):
        notes.append(f"{name}: expected visible label not found: {expected}")
    path = OUT / f"{name}.png"
    try:
        with path.open("wb") as target:
            result = subprocess.run(["adb", "exec-out", "screencap", "-p"], check=False,
                                    stdout=target, stderr=subprocess.PIPE, timeout=30)
    except Exception as exc:
        notes.append(f"{name}: screenshot capture failed: {exc}")
        return False
    if result.returncode != 0 or not path.exists() or path.stat().st_size < 2048:
        notes.append(f"{name}: screenshot capture failed")
        return False
    print(f"Captured {name}: {path.stat().st_size} bytes")
    return True


def open_more_and_capture(notes: list[str], name: str = "navigation-drawer") -> bool:
    opened = tap_label("More options", timeout=3) or tap_label("More destinations", timeout=3)
    if not opened:
        notes.append(f"{name}: More options / More destinations trigger not found")
        return False
    capture(name, notes)
    return True


def back_to_explore(notes: list[str]) -> bool:
    adb("shell", "input", "keyevent", "4", check=False)
    time.sleep(2)
    if wait_for_label("Explore", timeout=5):
        return True
    if tap_label("Go back", timeout=2) or tap_label("Back", timeout=2):
        return wait_for_label("Explore", timeout=5)
    notes.append("Could not return to Explore after a destination capture")
    return False


def capture_destination(label: str, filename: str, notes: list[str]) -> None:
    if not tap_label(label, timeout=5, scroll=True):
        notes.append(f"{filename}: navigation target not found: {label}")
        return
    time.sleep(2)
    capture(filename, notes, expected=label)


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    notes = [
        "Screenshots captured on a disposable Android emulator.",
        "Two synthetic Aura-themed PNGs are seeded so media-dependent pages can be opened.",
        "No personal user files or accounts are used.",
    ]
    apk = ROOT / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
    if not apk.exists():
        notes.append(f"Debug APK missing: {apk}")
        (OUT / "capture-notes.txt").write_text("\n".join(notes))
        return 2

    serial = wait_for_emulator(timeout=180)
    os.environ["AURA_ADB_SERIAL"] = serial
    print(f"Using Android emulator {serial}")
    adb("wait-for-device", timeout=60)
    adb("get-state", capture=True, timeout=30)
    print(f"Installing x86_64 debug APK ({apk.stat().st_size} bytes)")
    adb("install", "-r", str(apk), timeout=360)
    for file in make_demo_media():
        adb("shell", "mkdir", "-p", "/sdcard/DCIM/Camera")
        adb("push", str(file), f"/sdcard/DCIM/Camera/{file.name}", timeout=60)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
            "-d", f"file:///sdcard/DCIM/Camera/{file.name}", check=False)

    for permission in ("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO",
                      "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"):
        adb("shell", "pm", "grant", PACKAGE, permission, check=False)
    adb("shell", "settings", "put", "system", "font_scale", "1.0", check=False)
    adb("shell", "cmd", "uimode", "night", "yes", check=False)
    adb("shell", "am", "force-stop", PACKAGE, check=False)
    adb("shell", "am", "start", "-n", ACTIVITY, timeout=60)
    time.sleep(8)
    adb("shell", "input", "tap", "16", "16", check=False)
    time.sleep(3)

    if not wait_for_label("Your moments", timeout=20):
        capture("00-launch-or-first-run", notes)
        notes.append("Library title was not exposed; navigation captures were stopped.")
        (OUT / "capture-notes.txt").write_text("\n".join(notes))
        return 0

    capture("01-photos-library", notes, expected="Your moments")

    # Navigation drawer and Albums.
    if open_more_and_capture(notes):
        if tap_label("Albums", timeout=6):
            capture("02-albums", notes, expected="Albums")
            album_detail_open = False
            if tap_label("Camera", timeout=4):
                album_detail_open = True
                capture("03-camera-album-detail", notes, expected="Camera")
                if tap_label("Aura-Silver-Aura-01.png", timeout=5):
                    capture("04-media-viewer", notes, expected="Edit")
                    if tap_label("Edit", timeout=4):
                        capture("05-photo-editor", notes)
                        adb("shell", "input", "keyevent", "4", check=False)
                        time.sleep(2)
                    adb("shell", "input", "keyevent", "4", check=False)
                    time.sleep(2)
                else:
                    notes.append("Media viewer: seeded photo tile was not reachable from Camera.")
            else:
                notes.append("Camera album detail: Camera album row not found.")
            if album_detail_open:
                adb("shell", "input", "keyevent", "4", check=False)
                time.sleep(2)
            if tap_label("Recently deleted", timeout=4, scroll=True):
                capture("06-recently-deleted", notes)
                adb("shell", "input", "keyevent", "4", check=False)
                time.sleep(2)
            if open_more_and_capture(notes, name="navigation-drawer-from-albums"):
                if tap_label("Explore", timeout=5):
                    time.sleep(2)
                    capture("07-explore", notes, expected="Your library, tools")
                else:
                    notes.append("Explore destination not found in Albums navigation sheet.")
        else:
            notes.append("Albums destination was not found in the navigation sheet.")

    if not wait_for_label("Your library, tools", timeout=4):
        if open_more_and_capture(notes, name="navigation-drawer-recovery") and tap_label("Explore", timeout=5):
            time.sleep(2)
            capture("07-explore", notes)

    if wait_for_label("Your library, tools", timeout=5):
        if tap_label("AI Erase", timeout=4, scroll=True):
            capture("08-ai-erase", notes)
            adb("shell", "input", "keyevent", "4", check=False)
            time.sleep(2)
        if tap_label("Tone editor", timeout=4, scroll=True):
            capture("09-tone-editor", notes)
            adb("shell", "input", "keyevent", "4", check=False)
            time.sleep(2)

        for label, filename in (
            ("People", "10-people"),
            ("AI Sets", "11-ai-sets"),
            ("Generation Intelligence", "12-generation-intelligence"),
            ("Image Studio", "13-image-studio"),
            ("Optimize", "14-optimize"),
            ("Recently Deleted", "15-recently-deleted-from-explore"),
            ("Settings", "16-settings"),
        ):
            if not wait_for_label("Your library, tools", timeout=4) and not back_to_explore(notes):
                break
            capture_destination(label, filename, notes)
            back_to_explore(notes)

        if open_more_and_capture(notes, name="navigation-drawer-for-agent"):
            if tap_label("Aura Agent", timeout=5):
                capture("17-aura-agent", notes)
            else:
                notes.append("Aura Agent row not found in navigation sheet.")
    else:
        notes.append("Explore screen was not reachable; feature destination captures were skipped.")

    images = sorted(OUT.glob("*.png"))
    notes.append(f"Captured screenshot count: {len(images)}")
    notes.append("Captured files:")
    notes.extend(f"- {p.name} ({p.stat().st_size} bytes)" for p in images)
    if len(images) < 8:
        notes.append("Coverage is partial. Missing screens are listed above, not represented as captured.")
    (OUT / "capture-notes.txt").write_text("\n".join(notes) + "\n")
    print("\n".join(notes))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        OUT.mkdir(parents=True, exist_ok=True)
        previous = (OUT / "capture-notes.txt").read_text() if (OUT / "capture-notes.txt").exists() else ""
        (OUT / "capture-notes.txt").write_text(previous + f"\nCapture script error: {type(exc).__name__}: {exc}\n")
        raise
