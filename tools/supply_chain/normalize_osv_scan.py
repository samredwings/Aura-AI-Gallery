#!/usr/bin/env python3
"""Normalize OSV-Scanner v2 JSON into the policy checker's stable record format.

Severity is taken from the advisory's database_specific.severity. Missing or
unrecognized values become UNKNOWN and fail closed; this tool does not infer
severity from incomplete CVSS vectors.
"""
import argparse
import json
import sys
from pathlib import Path

KNOWN = {"CRITICAL", "HIGH", "MODERATE", "MEDIUM", "LOW", "UNKNOWN"}


def build(report):
    if not isinstance(report, dict) or not isinstance(report.get("results"), list):
        raise ValueError("OSV report must contain a results array")
    records = []
    for result in report["results"]:
        if not isinstance(result, dict):
            raise ValueError("OSV result must be an object")
        for package_entry in result.get("packages", []):
            package_data = package_entry.get("package") or {}
            name = package_data.get("name")
            version = package_data.get("version")
            ecosystem = package_data.get("ecosystem")
            if not isinstance(name, str) or not name:
                raise ValueError("OSV package missing name")
            package = f"{ecosystem}:{name}@{version}" if ecosystem and version else name
            for vulnerability in package_entry.get("vulnerabilities", []):
                vuln_id = vulnerability.get("id")
                if not isinstance(vuln_id, str) or not vuln_id:
                    raise ValueError("OSV vulnerability missing id")
                database_specific = vulnerability.get("database_specific") or {}
                severity = str(database_specific.get("severity") or "UNKNOWN").upper()
                if severity == "MODERATE":
                    severity = "MEDIUM"
                if severity not in KNOWN:
                    severity = "UNKNOWN"
                records.append({
                    "id": vuln_id,
                    "package": package,
                    "severity": severity,
                    "version": version,
                    "ecosystem": ecosystem,
                    "source": (result.get("source") or {}).get("path"),
                })
    return sorted(records, key=lambda x: (x["id"], x["package"], x["severity"]))


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", required=True)
    parser.add_argument("--out", required=True)
    args = parser.parse_args(argv)
    try:
        report = json.loads(Path(args.input).read_text(encoding="utf-8"))
        records = build(report)
        output = Path(args.out)
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(records, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        print(f"wrote {output} vulnerabilities={len(records)}")
        return 0
    except (OSError, json.JSONDecodeError, KeyError, TypeError, ValueError) as exc:
        print(f"OSV normalization error: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
