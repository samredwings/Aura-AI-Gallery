#!/usr/bin/env python3
"""Verify that release minification preserves ONNX JNI names and disables ORT telemetry."""
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAPPING = ROOT / "app/build/outputs/mapping/release/mapping.txt"
APK_DIR = ROOT / "app/build/outputs/apk/release"
MERGED_MANIFEST_DIR = ROOT / "app/build/intermediates/merged_manifest/release"
APPLICATION_SOURCE = ROOT / "app/src/main/java/ai/sakana/aura/gallery/AuraGalleryApplication.kt"
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
REQUIRED_CLASSES = (
    "TensorInfo",
    "OrtException",
    "OnnxJavaType",
    "NodeInfo",
    "MapInfo",
    "SequenceInfo",
    "OnnxTensor",
    "OnnxMap",
    "OnnxSequence",
    "OnnxSparseTensor",
    "OnnxValue",
    "OnnxModelMetadata",
    "OrtSession",
)


def fail(message):
    print(f"ONNX release contract failed: {message}", file=sys.stderr)
    raise SystemExit(1)


def main():
    if not MAPPING.is_file():
        fail(f"R8 mapping file is missing: {MAPPING}")
    class_map = {}
    for line in MAPPING.read_text(encoding="utf-8").splitlines():
        match = re.match(r"^(\S+) -> (\S+):$", line)
        if match:
            class_map[match.group(1)] = match.group(2)

    renamed = []
    for simple_name in REQUIRED_CLASSES:
        original = f"ai.onnxruntime.{simple_name}"
        mapped = class_map.get(original)
        if mapped is not None and mapped != original:
            renamed.append(f"{original} -> {mapped}")
    if renamed:
        fail("JNI wrapper classes were renamed by R8; " + "; ".join(renamed))

    apks = list(APK_DIR.glob("*.apk"))
    if not apks:
        fail(f"minified release APK is missing under {APK_DIR}")
    required_descriptors = {
        f"Lai/onnxruntime/{simple_name};".encode("ascii"): simple_name
        for simple_name in REQUIRED_CLASSES
    }
    dex_entries_checked = 0
    missing_descriptors = set(required_descriptors.values())
    try:
        for apk in apks:
            with zipfile.ZipFile(apk) as archive:
                for entry in archive.namelist():
                    if not re.fullmatch(r"classes(?:[0-9]+)?\\.dex", entry):
                        continue
                    dex_entries_checked += 1
                    dex_bytes = archive.read(entry)
                    for descriptor, simple_name in required_descriptors.items():
                        if descriptor in dex_bytes:
                            missing_descriptors.discard(simple_name)
    except (OSError, zipfile.BadZipFile) as error:
        fail(f"cannot inspect minified release APK DEX files: {error}")
    if dex_entries_checked == 0:
        fail("minified release APK contains no DEX files")
    if missing_descriptors:
        fail("ONNX JNI wrapper classes are absent from the minified APK: " +
             ", ".join(sorted(missing_descriptors)))

    manifests = list(MERGED_MANIFEST_DIR.rglob("AndroidManifest.xml"))
    if not manifests:
        fail(f"merged release manifest is missing under {MERGED_MANIFEST_DIR}")
    for manifest in manifests:
        try:
            root = ET.parse(manifest).getroot()
        except ET.ParseError as error:
            fail(f"cannot parse merged manifest {manifest}: {error}")
        for provider in root.findall(".//provider"):
            name = provider.attrib.get(ANDROID_NS + "name", "")
            if name == "ai.onnxruntime.TelemetryInitializer":
                fail(f"ONNX Runtime telemetry initializer remains in {manifest}")

    source = APPLICATION_SOURCE.read_text(encoding="utf-8")
    if 'Os.setenv("ORT_DISABLE_TELEMETRY", "1", true)' not in source:
        fail("AuraGalleryApplication must disable ORT telemetry before runtime initialization")

    print(
        "ONNX release contract passed: required JNI wrappers keep their names, "
        "the telemetry initializer is absent, and the process telemetry flag is set."
    )


if __name__ == "__main__":
    main()
