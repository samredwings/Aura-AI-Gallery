#!/usr/bin/env python3
"""Extract a conservative SPDX license map from a resolved CycloneDX SBOM.

Only a single declared SPDX ID is accepted automatically. Expressions, names and
multiple license alternatives are preserved as review markers so the policy gate
requires an explicit, expiring decision instead of guessing.
"""
import argparse
import json
import sys
from pathlib import Path


def component_key(component):
    group, name = component.get("group"), component.get("name")
    if group and name:
        return f"{group}:{name}"
    if component.get("purl"):
        return f"purl:{component['purl']}"
    return None


def declared_license(component):
    entries = component.get("licenses") or []
    if not entries:
        return "UNKNOWN"
    values = []
    for entry in entries:
        if not isinstance(entry, dict):
            values.append("UNKNOWN")
            continue
        license_data = entry.get("license") or {}
        expression = entry.get("expression")
        if isinstance(license_data.get("id"), str) and license_data["id"].strip():
            values.append(license_data["id"].strip())
        elif isinstance(expression, str) and expression.strip():
            values.append("EXPRESSION:" + expression.strip())
        elif isinstance(license_data.get("name"), str) and license_data["name"].strip():
            values.append("NAME:" + license_data["name"].strip())
        else:
            values.append("UNKNOWN")
    values = sorted(set(values))
    if len(values) == 1:
        return values[0]
    return "MULTIPLE:" + "|".join(values)


def is_project_component(component):
    # CycloneDX Gradle 3.x emits local subprojects as Maven-like PURLs with
    # project_path=...; they are not third-party dependencies with a license.
    return "project_path=" in str(component.get("purl") or "")


def build(sbom):
    if not isinstance(sbom, dict) or not isinstance(sbom.get("components"), list):
        raise ValueError("CycloneDX SBOM must contain a components array")
    root_ref = (sbom.get("metadata") or {}).get("component", {}).get("bom-ref")
    result = {}
    for component in sbom["components"]:
        if not isinstance(component, dict) or component.get("type") != "library":
            continue
        if component.get("bom-ref") == root_ref or is_project_component(component):
            continue
        key = component_key(component)
        if not key:
            raise ValueError("library component missing group/name and purl")
        value = declared_license(component)
        previous = result.get(key)
        if previous and previous != value:
            values = sorted(set(previous.removeprefix("MULTIPLE:").split("|")
                                + value.removeprefix("MULTIPLE:").split("|")))
            result[key] = "MULTIPLE:" + "|".join(values)
        else:
            result[key] = value
    return dict(sorted(result.items()))


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--sbom", required=True)
    parser.add_argument("--out", required=True)
    args = parser.parse_args(argv)
    try:
        sbom = json.loads(Path(args.sbom).read_text(encoding="utf-8"))
        mapping = build(sbom)
        output = Path(args.out)
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(mapping, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        print(f"wrote {output} components={len(mapping)}")
        return 0
    except (OSError, json.JSONDecodeError, ValueError) as exc:
        print(f"license-map error: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
