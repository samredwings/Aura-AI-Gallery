#!/usr/bin/env python3
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import validate_evidence as validator
import capture_device_snapshot as snapshot

RUN = {"media_items": 1001, "frames": 500, "within_16ms_pct": 96.4, "jank_pct": 3.6,
       "p50_ms": 8.0, "p90_ms": 12.0, "p95_ms": 14.0, "p99_ms": 18.0,
       "java_heap_kb": 24576, "native_heap_kb": 32768, "pss_kb": 180000,
       "started_utc": "2026-12-23T00:00:00Z", "ended_utc": "2026-12-23T00:02:00Z"}
BASE = {
    "gate_id": "PERF-01", "status": "passed", "operator": "operator-1",
    "timestamp_utc": "2026-12-23T00:02:00Z", "app_sha": "a" * 40,
    "build_variant": "release-unsigned",
    "device": {"model": "test-device", "android_api": 34, "physical": True, "ram_mb": 8192,
               "thermal_status_start": "NONE", "thermal_status_end": "NONE"},
    "raw_artifacts": ["artifacts/perf-run.log"],
    "metrics": {"warmup_swipes_per_direction": 20, "runs": [dict(RUN, trial=1), dict(RUN, trial=2), dict(RUN, trial=3)]},
}


def check(record):
    with tempfile.TemporaryDirectory() as temp_dir:
        path = Path(temp_dir) / "evidence.json"
        path.write_text(json.dumps(record), encoding="utf-8")
        return validator.check(path)


class EvidenceValidationTests(unittest.TestCase):
    def test_valid_physical_perf_evidence(self):
        self.assertEqual(check(BASE), [])

    def test_emulator_cannot_pass_perf(self):
        record = json.loads(json.dumps(BASE))
        record["device"]["physical"] = False
        self.assertTrue(check(record))

    def test_two_runs_rejected(self):
        record = json.loads(json.dumps(BASE))
        record["metrics"]["runs"] = record["metrics"]["runs"][:2]
        self.assertTrue(check(record))

    def test_more_than_three_trials_rejected(self):
        record = json.loads(json.dumps(BASE))
        record["metrics"]["runs"].append(dict(RUN, trial=4))
        self.assertTrue(check(record))

    def test_jank_must_match_within_16ms_percentage(self):
        record = json.loads(json.dumps(BASE))
        record["metrics"]["runs"][0]["jank_pct"] = 10.0
        self.assertTrue(any("jank_pct" in error for error in check(record)))

    def test_run_below_95_percent_rejected(self):
        record = json.loads(json.dumps(BASE))
        record["metrics"]["runs"][1]["within_16ms_pct"] = 94.9
        self.assertTrue(check(record))

    def test_missing_frame_count_rejected(self):
        record = json.loads(json.dumps(BASE))
        record["metrics"]["runs"][0]["frames"] = 0
        self.assertTrue(check(record))

    def test_credential_rejected(self):
        record = json.loads(json.dumps(BASE))
        record["notes"] = "hf_" + "a" * 30
        self.assertTrue(check(record))

    def test_credential_like_field_name_rejected(self):
        record = json.loads(json.dumps(BASE))
        record["metrics"]["api_token"] = "[redacted]"
        self.assertTrue(check(record))

    def test_short_sha_rejected(self):
        record = json.loads(json.dumps(BASE))
        record["app_sha"] = "abc"
        self.assertTrue(check(record))

    def test_non_utc_timestamp_rejected(self):
        record = json.loads(json.dumps(BASE))
        record["timestamp_utc"] = "2026-12-23T00:02:00+06:00"
        self.assertTrue(check(record))

    def test_perf_requires_native_heap_pss_and_thermal_state(self):
        record = json.loads(json.dumps(BASE))
        record["metrics"]["runs"][0].pop("native_heap_kb")
        record["device"].pop("thermal_status_end")
        errors = check(record)
        self.assertTrue(any("native_heap_kb" in error for error in errors))
        self.assertTrue(any("thermal_status_end" in error for error in errors))

    def test_perf_percentiles_must_be_ordered(self):
        record = json.loads(json.dumps(BASE))
        record["metrics"]["runs"][0]["p90_ms"] = 6.0
        self.assertTrue(any("monotonic" in error for error in check(record)))

    def test_device_snapshot_parses_heap_pss_and_ram(self):
        meminfo = "Java Heap: 12000 kB\nNative Heap: 8000 kB\nTOTAL PSS: 90000 kB\n"
        self.assertEqual(snapshot.parse_meminfo(meminfo), {
            "java_heap_kb": 12000, "native_heap_kb": 8000, "pss_kb": 90000
        })
        self.assertEqual(snapshot.parse_total_ram_mb("MemTotal:       8192000 kB\n"), 8000)
        self.assertEqual(snapshot.parse_thermal_status("Thermal Status: 0\n"), "NONE")
        self.assertEqual(snapshot.parse_thermal_status("mStatus=3\n"), "SEVERE")
        self.assertEqual(snapshot.parse_thermal_status("no thermal state available\n"), "UNKNOWN")

    def test_perf_rejects_thermally_biased_runs(self):
        record = json.loads(json.dumps(BASE))
        record["device"]["thermal_status_start"] = "MODERATE"
        record["device"]["thermal_status_end"] = "SEVERE"
        errors = check(record)
        self.assertTrue(any("start at thermal status NONE" in error for error in errors))
        self.assertTrue(any("end at thermal status NONE or LIGHT" in error for error in errors))


if __name__ == "__main__":
    unittest.main()
