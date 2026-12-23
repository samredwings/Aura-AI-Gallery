#!/usr/bin/env python3
"""Generate a CycloneDX 1.5 SBOM of DECLARED dependencies from gradle/libs.versions.toml.

Scope: declared coordinates only (no transitive resolution). It is NOT a substitute for a
resolved-graph SBOM produced by a Gradle plugin in CI. Versions come from the catalog;
BOM-managed entries (no version) are emitted with the BOM version in a property.
"""
import argparse, json, re, sys, tomllib, uuid
from datetime import datetime, timezone
from pathlib import Path

def build(catalog: Path, app_sha: str, deterministic: bool):
    data = tomllib.loads(catalog.read_text(encoding="utf-8"))
    versions = data.get("versions", {})
    comps, seen = [], set()
    for alias, spec in sorted(data.get("libraries", {}).items()):
        if isinstance(spec, str):
            group, name, ver = (spec.split(":") + [None])[:3]
        else:
            module = spec.get("module") or f"{spec['group']}:{spec['name']}"
            group, name = module.split(":")
            ver = spec.get("version")
            if isinstance(ver, dict):
                ver = versions.get(ver.get("ref"))
            elif "version" in spec and isinstance(spec["version"], str):
                ver = spec["version"]
            elif "version.ref" in spec:
                ver = versions.get(spec["version.ref"])
        key = (group, name, ver)
        if key in seen:
            continue
        seen.add(key)
        c = {"type": "library", "group": group, "name": name,
             "bom-ref": f"pkg:maven/{group}/{name}@{ver or 'bom-managed'}",
             "purl": f"pkg:maven/{group}/{name}" + (f"@{ver}" if ver else ""),
             "properties": [{"name": "aura:source", "value": "libs.versions.toml (declared)"}]}
        if ver:
            c["version"] = ver
        else:
            c["properties"].append({"name": "aura:version", "value": "managed by BOM; resolve in CI"})
        comps.append(c)
    for alias, spec in sorted(data.get("plugins", {}).items()):
        ver = versions.get(spec.get("version", {}).get("ref")) if isinstance(spec.get("version"), dict) else spec.get("version")
        pid = spec["id"]
        comps.append({"type": "application", "name": pid, "version": ver or "unspecified",
                      "bom-ref": f"gradle-plugin:{pid}@{ver}",
                      "properties": [{"name": "aura:source", "value": "libs.versions.toml plugins (declared)"}]})
    ts = "1970-01-01T00:00:00Z" if deterministic else datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    return {"bomFormat": "CycloneDX", "specVersion": "1.5", "version": 1,
            "serialNumber": "urn:uuid:" + (str(uuid.UUID(int=0)) if deterministic else str(uuid.uuid4())),
            "metadata": {"timestamp": ts,
                         "component": {"type": "application", "name": "AuraGallery",
                                       "version": app_sha or "unknown", "bom-ref": "aura-gallery"},
                         "properties": [{"name": "aura:sbom-scope", "value": "declared-only"}]},
            "components": comps}

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--catalog", default="gradle/libs.versions.toml")
    ap.add_argument("--out", default="build/sbom/aura-declared.cdx.json")
    ap.add_argument("--app-sha", default="")
    ap.add_argument("--deterministic", action="store_true")
    a = ap.parse_args()
    bom = build(Path(a.catalog), a.app_sha, a.deterministic)
    out = Path(a.out); out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(bom, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(f"wrote {out} components={len(bom['components'])}")

if __name__ == "__main__":
    sys.exit(main())
