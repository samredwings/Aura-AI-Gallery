#!/usr/bin/env python3
"""Validate acceptance evidence JSON records and check for accidental secret disclosure.

A passed physical performance gate requires auditable per-run evidence, not just
an overall claim. The validator is intentionally stdlib-only.
"""
import json
import re
import sys
from datetime import datetime
from pathlib import Path

SECRET = re.compile(
    r"(hf_[A-Za-z0-9]{20,}|AIza[0-9A-Za-z_\-]{35}|"
    r"gh[pousr]_[A-Za-z0-9]{20,}|sk-[A-Za-z0-9]{20,}|"
    r"-----BEGIN [A-Z ]*PRIVATE KEY-----|(?i:bearer)\s+[A-Za-z0-9._\-]{20,}|"
    r"(?i:store_?password|key_?password)\s*[:=]\s*\S+)"
)
REQ = ["gate_id", "status", "operator", "timestamp_utc", "app_sha",
       "build_variant", "device", "raw_artifacts"]
STATUS = {"passed", "failed", "skipped", "not_run", "external_pending"}
BUILD_VARIANTS = {"debug", "release-unsigned", "release-signed"}
GATE_ID = re.compile(r"^(PERF|MEM|PERM|AGENT|HF|COLAB|A11Y|INSTALL|BACKUP|SIGN)-[0-9]{2}$")
SECRET_FIELD = re.compile(r"(token|authorization|api[_-]?key|password|secret)", re.I)


def _valid_utc_timestamp(value):
    if not isinstance(value, str) or not value.endswith("Z"):
        return False
    try:
        datetime.fromisoformat(value[:-1] + "+00:00")
        return True
    except ValueError:
        return False


def _contains_secret_field(value):
    if isinstance(value, dict):
        return any(SECRET_FIELD.search(str(key)) or _contains_secret_field(child)
                   for key, child in value.items())
    if isinstance(value, list):
        return any(_contains_secret_field(child) for child in value)
    return False


def check(path: Path):
    errors = []
    text = path.read_text(encoding="utf-8")
    if SECRET.search(text):
        errors.append("possible credential/token present")
    try:
        data = json.loads(text)
    except json.JSONDecodeError as exc:
        return errors + [f"invalid JSON: {exc}"]
    if not isinstance(data, dict):
        return errors + ["evidence record must be a JSON object"]
    for key in REQ:
        if key not in data:
            errors.append(f"missing {key}")
    if errors:
        return errors

    if not isinstance(data["gate_id"], str) or not GATE_ID.fullmatch(data["gate_id"]):
        errors.append("invalid gate_id")
    if data["status"] not in STATUS:
        errors.append("bad status")
    if not isinstance(data["operator"], str) or not data["operator"].strip():
        errors.append("operator must be a non-empty string")
    if not _valid_utc_timestamp(data["timestamp_utc"]):
        errors.append("timestamp_utc must be an ISO-8601 UTC timestamp ending in Z")
    if not isinstance(data["app_sha"], str) or not re.fullmatch(r"[0-9a-f]{40}", data["app_sha"]):
        errors.append("app_sha must be full 40-char lowercase SHA")
    if data["build_variant"] not in BUILD_VARIANTS:
        errors.append("invalid build_variant")
    if not isinstance(data["device"], dict):
        errors.append("device must be an object")
    else:
        if not isinstance(data["device"].get("model"), str) or not data["device"]["model"].strip():
            errors.append("device.model must be recorded")
        if not isinstance(data["device"].get("android_api"), int) or data["device"]["android_api"] < 1:
            errors.append("device.android_api must be a positive integer")
        if not isinstance(data["device"].get("physical"), bool):
            errors.append("device.physical must be boolean")
    if not isinstance(data["raw_artifacts"], list) or any(
        not isinstance(item, str) or not item.strip() for item in data["raw_artifacts"]
    ):
        errors.append("raw_artifacts must be an array of non-empty paths/URLs")

    if _contains_secret_field(data):
        errors.append("credential-like field name present; remove it even when redacted")

    if data["status"] == "passed":
        if not data["raw_artifacts"]:
            errors.append("passed requires raw_artifacts")
        gate = data["gate_id"]
        if gate.startswith(("PERF", "MEM")) and (
            not isinstance(data["device"], dict) or data["device"].get("physical") is not True
        ):
            errors.append("PERF/MEM pass requires physical device")
        if gate == "PERF-01":
            metrics = data.get("metrics")
            runs = metrics.get("runs") if isinstance(metrics, dict) else None
            if not isinstance(runs, list) or len(runs) != 3:
                errors.append("PERF-01 needs exactly three recorded physical-device trials")
            else:
                for index, run in enumerate(runs, 1):
                    if not isinstance(run, dict):
                        errors.append(f"PERF-01 run {index} must be an object")
                        continue
                    if run.get("trial") != index:
                        errors.append(f"PERF-01 run {index} must have trial={index}")
                    if run.get("media_items", 0) < 1000:
                        errors.append(f"PERF-01 run {index} needs >=1000 media items")
                    if run.get("frames", 0) <= 0:
                        errors.append(f"PERF-01 run {index} needs a positive frame count")
                    try:
                        within = float(run["within_16ms_pct"])
                    except (KeyError, TypeError, ValueError):
                        errors.append(f"PERF-01 run {index} needs within_16ms_pct")
                    else:
                        if not 0 <= within <= 100:
                            errors.append(f"PERF-01 run {index} has invalid within_16ms_pct")
                        elif within < 95:
                            errors.append(f"PERF-01 run {index} is below the 95% within-16ms target")
                    percentile_values = []
                    for percentile in ("p50_ms", "p90_ms", "p95_ms", "p99_ms"):
                        try:
                            value = float(run[percentile])
                            if value < 0:
                                raise ValueError
                            percentile_values.append(value)
                        except (KeyError, TypeError, ValueError):
                            errors.append(f"PERF-01 run {index} needs non-negative {percentile}")
                    if len(percentile_values) == 4 and percentile_values != sorted(percentile_values):
                        errors.append(f"PERF-01 run {index} frame-time percentiles must be monotonic")
                    try:
                        jank = float(run["jank_pct"])
                        if not 0 <= jank <= 5.0:
                            raise ValueError
                        if "within_16ms_pct" in run and abs(jank - (100.0 - within)) > 0.1:
                            errors.append(f"PERF-01 run {index} jank_pct must equal 100 - within_16ms_pct")
                    except (KeyError, TypeError, ValueError):
                        errors.append(f"PERF-01 run {index} needs jank_pct in [0,5]")
                    for memory_metric in ("java_heap_kb", "native_heap_kb", "pss_kb"):
                        try:
                            if int(run[memory_metric]) < 0:
                                raise ValueError
                        except (KeyError, TypeError, ValueError):
                            errors.append(f"PERF-01 run {index} needs non-negative {memory_metric}")
                    if not _valid_utc_timestamp(run.get("started_utc")) or not _valid_utc_timestamp(run.get("ended_utc")):
                        errors.append(f"PERF-01 run {index} needs ISO-8601 UTC start/end timestamps")
            if not isinstance(metrics, dict) or not isinstance(metrics.get("warmup_swipes_per_direction"), int) or metrics.get("warmup_swipes_per_direction", 0) <= 0:
                errors.append("PERF-01 needs a positive warmup_swipes_per_direction value")
            if not isinstance(data["device"].get("thermal_status_start"), str) or not data["device"].get("thermal_status_start", "").strip():
                errors.append("PERF-01 needs device.thermal_status_start")
            if not isinstance(data["device"].get("thermal_status_end"), str) or not data["device"].get("thermal_status_end", "").strip():
                errors.append("PERF-01 needs device.thermal_status_end")
            # Reject thermally biased runs: start cool and do not finish in a
            # throttled/severe state. UNKNOWN is not acceptable for a pass.
            if data["device"].get("thermal_status_start") != "NONE":
                errors.append("PERF-01 must start at thermal status NONE")
            if data["device"].get("thermal_status_end") not in {"NONE", "LIGHT"}:
                errors.append("PERF-01 must end at thermal status NONE or LIGHT")
        if isinstance(data["gate_id"], str) and data["gate_id"].startswith("HF"):
            if _contains_secret_field(data.get("metrics", {})):
                errors.append("HF record must not contain credential-like fields")
    return errors


def main(argv):
    if not argv:
        print("usage: validate_evidence.py FILE...")
        return 2
    failed = 0
    for argument in argv:
        errors = check(Path(argument))
        print(("FAIL " if errors else "OK   ") + argument +
              ("" if not errors else " :: " + "; ".join(errors)))
        failed += bool(errors)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
