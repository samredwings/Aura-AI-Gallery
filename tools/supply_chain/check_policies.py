#!/usr/bin/env python3
"""Evaluate license and vulnerability policy against a CycloneDX SBOM and normalized scanner output.

License input:
  --sbom resolved.cdx.json --license-map licenses.json
  license map shape: {"group:name": "SPDX-ID"}

Vulnerability input:
  --scan normalized-osv.json
  normalized records contain id, package, severity, and optional source/version.

Exit 0 = pass, 1 = policy violation, 2 = invalid input. Unknown severity fails closed.
Exceptions/suppressions require reason, owner and an unexpired ISO date within policy limits.
"""
import argparse
import json
import sys
from datetime import date, timedelta
from pathlib import Path

KNOWN_SEVERITIES = {"CRITICAL", "HIGH", "MEDIUM", "LOW", "UNKNOWN"}


def load(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def valid_entry(entry, today, max_days, errors, label):
    if not isinstance(entry, dict):
        errors.append(f"{label}: entry must be an object")
        return False
    for key in ("reason", "owner", "expires"):
        if not isinstance(entry.get(key), str) or not entry[key].strip():
            errors.append(f"{label}: missing '{key}'")
            return False
    try:
        expires = date.fromisoformat(entry["expires"])
    except (TypeError, ValueError):
        errors.append(f"{label}: bad expires date")
        return False
    if expires < today:
        errors.append(f"{label}: expired {expires}")
        return False
    if max_days and expires > today + timedelta(days=max_days):
        errors.append(f"{label}: expiry beyond {max_days} days")
        return False
    return True


def is_project_component(component):
    # CycloneDX Gradle 3.x represents local subprojects with a project_path PURL.
    return "project_path=" in str(component.get("purl") or "")


def component_key(component):
    group = component.get("group")
    name = component.get("name")
    if group and name:
        return f"{group}:{name}"
    purl = component.get("purl")
    if purl:
        return f"purl:{purl}"
    return None


def check_licenses(sbom, license_map, policy, today):
    errors, notes = [], []
    if not isinstance(sbom, dict) or not isinstance(sbom.get("components"), list):
        return ["SBOM must contain a components array"], []
    if not isinstance(license_map, dict):
        return ["license map must be a JSON object"], []
    exceptions = {}
    for entry in policy.get("exceptions", []):
        if not isinstance(entry, dict) or not entry.get("component"):
            errors.append("license exception: missing component")
            continue
        key = entry["component"]
        if key in exceptions:
            errors.append(f"license exception {key}: duplicate exception")
        exceptions[key] = entry

    root_ref = (sbom.get("metadata") or {}).get("component", {}).get("bom-ref")
    seen = set()
    for component in sbom["components"]:
        if not isinstance(component, dict) or component.get("type") != "library":
            continue
        if is_project_component(component):
            continue
        if component.get("bom-ref") == root_ref:
            continue
        key = component_key(component)
        if not key:
            errors.append("SBOM library component has neither group/name nor purl")
            continue
        license_id = license_map.get(key, "UNKNOWN")
        if isinstance(license_id, list):
            license_id = "MULTIPLE:" + "|".join(sorted(str(item) for item in license_id))
        if not isinstance(license_id, str) or not license_id.strip():
            license_id = "UNKNOWN"
        # The resolved graph can repeat one coordinate across variants. Review it once.
        if (key, license_id) in seen:
            continue
        seen.add((key, license_id))
        if license_id in policy.get("allow", []):
            continue
        if license_id in policy.get("deny", []):
            errors.append(f"{key}: denied license {license_id}")
            continue
        exception = exceptions.get(key)
        if exception and valid_entry(exception, today, 365, errors, f"exception {key}"):
            notes.append(f"{key}: {license_id} accepted by documented exception")
            continue
        if not exception:
            errors.append(f"{key}: license '{license_id}' requires review/exception")
    return errors, notes


def _license_delta(current_sbom, base_sbom, current_map, base_map):
    """Return only current components that are new or whose declared license changed."""
    if not isinstance(current_sbom, dict) or not isinstance(current_sbom.get("components"), list):
        raise ValueError("current SBOM must contain a components array")
    if not isinstance(base_sbom, dict) or not isinstance(base_sbom.get("components"), list):
        raise ValueError("base SBOM must contain a components array")

    def identities(sbom):
        result = set()
        for component in sbom["components"]:
            if not isinstance(component, dict) or component.get("type") != "library":
                continue
            if is_project_component(component):
                continue
            if component.get("bom-ref") == (sbom.get("metadata") or {}).get("component", {}).get("bom-ref"):
                continue
            key = component_key(component)
            if key:
                result.add(key)
        return result

    current_keys = identities(current_sbom)
    base_keys = identities(base_sbom)
    changed = {
        key for key in current_keys
        if key not in base_keys or current_map.get(key, "UNKNOWN") != base_map.get(key, "UNKNOWN")
    }
    components = [
        component for component in current_sbom["components"]
        if isinstance(component, dict) and component.get("type") == "library"
        and not is_project_component(component)
        and component.get("bom-ref") != (current_sbom.get("metadata") or {}).get("component", {}).get("bom-ref")
        and component_key(component) in changed
    ]
    return {"metadata": current_sbom.get("metadata", {}), "components": components}, {
        key: current_map.get(key, "UNKNOWN") for key in changed
    }


def _vulnerability_delta(current_scan, base_scan):
    """Return only new advisory/package/severity tuples versus the base scan."""
    if not isinstance(current_scan, list) or not isinstance(base_scan, list):
        raise ValueError("normalized vulnerability scans must be arrays")

    def identity(item):
        return (item.get("id"), item.get("package"), str(item.get("severity") or "UNKNOWN").upper())

    base = {identity(item) for item in base_scan if isinstance(item, dict)}
    return [item for item in current_scan if isinstance(item, dict) and identity(item) not in base]


def check_vulns(scan, policy, today):
    errors, notes = [], []
    if not isinstance(scan, list):
        return ["normalized vulnerability scan must be a JSON array"], []
    fail_levels = {str(value).upper() for value in policy.get("fail_on_severity", [])}
    warn_levels = {str(value).upper() for value in policy.get("warn_on_severity", [])}

    suppressions = {}
    for entry in policy.get("suppressions", []):
        if not isinstance(entry, dict) or not entry.get("id") or not entry.get("package"):
            errors.append("vulnerability suppression: missing id/package")
            continue
        key = (entry["id"], entry["package"])
        if key in suppressions:
            errors.append(f"suppression {key[0]}: duplicate suppression")
        suppressions[key] = entry

    for item in scan:
        if not isinstance(item, dict):
            errors.append("vulnerability record must be an object")
            continue
        vuln_id = item.get("id")
        package = item.get("package")
        raw_severity = item.get("severity")
        if not isinstance(vuln_id, str) or not vuln_id.strip():
            errors.append("vulnerability record missing id")
            continue
        if not isinstance(package, str) or not package.strip():
            errors.append(f"{vuln_id}: vulnerability record missing package")
            continue
        severity = str(raw_severity or "UNKNOWN").upper()
        if severity == "MODERATE":
            severity = "MEDIUM"
        if severity not in KNOWN_SEVERITIES:
            errors.append(f"{vuln_id} {package}: unrecognized severity '{severity}' (manual review required)")
            continue
        key = (vuln_id, package)
        suppression = suppressions.get(key)
        if severity in fail_levels:
            if suppression and valid_entry(
                suppression, today, policy.get("max_suppression_days", 90),
                errors, f"suppression {vuln_id}"
            ):
                notes.append(f"{vuln_id} {package}: suppressed until {suppression['expires']}")
            elif not suppression:
                errors.append(f"{vuln_id} {package} severity {severity}")
        elif severity in warn_levels:
            notes.append(f"{vuln_id} {package} severity {severity}")
        elif severity == "UNKNOWN":
            errors.append(f"{vuln_id} {package}: severity UNKNOWN requires manual review")
        else:
            notes.append(f"{vuln_id} {package} severity {severity} (below fail threshold)")
    return errors, notes


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--sbom")
    parser.add_argument("--license-map")
    parser.add_argument("--license-policy", default="config/license-policy.json")
    parser.add_argument("--scan")
    parser.add_argument("--base-sbom", help="Base-commit resolved SBOM; checks only added/changed license components")
    parser.add_argument("--base-license-map", help="License map for --base-sbom")
    parser.add_argument("--base-scan", help="Base-commit normalized OSV scan; checks only new findings")
    parser.add_argument("--vuln-policy", default="config/vulnerability-policy.json")
    parser.add_argument("--today", default=date.today().isoformat())
    args = parser.parse_args(argv)
    try:
        today = date.fromisoformat(args.today)
        errors = []
        if args.sbom:
            if not args.license_map:
                print("--license-map required")
                return 2
            current_sbom = load(args.sbom)
            current_map = load(args.license_map)
            if args.base_sbom or args.base_license_map:
                if not (args.base_sbom and args.base_license_map):
                    print("--base-sbom and --base-license-map must be supplied together")
                    return 2
                current_sbom, current_map = _license_delta(
                    current_sbom, load(args.base_sbom), current_map, load(args.base_license_map)
                )
                print(f"License delta components: {len(current_sbom['components'])}")
            license_errors, notes = check_licenses(
                current_sbom, current_map, load(args.license_policy), today
            )
            errors.extend(license_errors)
            for note in notes:
                print("NOTE:", note)
        if args.scan:
            current_scan = load(args.scan)
            if args.base_scan:
                current_scan = _vulnerability_delta(current_scan, load(args.base_scan))
                print(f"Vulnerability delta records: {len(current_scan)}")
            scan_errors, notes = check_vulns(current_scan, load(args.vuln_policy), today)
            errors.extend(scan_errors)
            for note in notes:
                print("NOTE:", note)
        if args.base_scan and not args.scan:
            print("--scan required when --base-scan is used")
            return 2
        if not (args.sbom or args.scan):
            print("nothing to check")
            return 2
    except (OSError, json.JSONDecodeError, KeyError, TypeError, ValueError) as exc:
        print("input error:", exc)
        return 2
    for error in errors:
        print("VIOLATION:", error)
    print(f"Policy result: {'FAIL' if errors else 'PASS'} ({len(errors)} violations)")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
