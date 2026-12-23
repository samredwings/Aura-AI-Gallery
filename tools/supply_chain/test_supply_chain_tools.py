#!/usr/bin/env python3
import gzip
import json
import sys
import tempfile
import unittest
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools/supply_chain"))
import check_policies as cp
import extract_license_map as lm
import generate_declared_sbom as g
import normalize_osv_scan as osv
import restore_gradle_verification_metadata as vm

LP = {"allow": ["Apache-2.0"], "deny": ["GPL-3.0-only"], "exceptions": []}
VP = {"fail_on_severity": ["CRITICAL", "HIGH", "UNKNOWN"],
      "warn_on_severity": ["MEDIUM", "LOW"], "max_suppression_days": 90, "suppressions": []}
TODAY = date(2026, 12, 23)
SBOM = {"metadata": {"component": {"bom-ref": "root"}},
        "components": [{"type": "library", "bom-ref": "dep", "group": "a", "name": "b"}]}


class SupplyChainPolicyTests(unittest.TestCase):
    def test_allowed_license(self):
        self.assertEqual(cp.check_licenses(SBOM, {"a:b": "Apache-2.0"}, LP, TODAY)[0], [])

    def test_denied_license(self):
        self.assertTrue(cp.check_licenses(SBOM, {"a:b": "GPL-3.0-only"}, LP, TODAY)[0])

    def test_unknown_license_fails(self):
        self.assertTrue(cp.check_licenses(SBOM, {}, LP, TODAY)[0])

    def test_exception_valid_and_expired(self):
        ok = dict(LP, exceptions=[{"component": "a:b", "reason": "r", "owner": "o", "expires": "2027-06-01"}])
        self.assertEqual(cp.check_licenses(SBOM, {"a:b": "MPL-2.0"}, ok, TODAY)[0], [])
        bad = dict(LP, exceptions=[{"component": "a:b", "reason": "r", "owner": "o", "expires": "2026-01-01"}])
        self.assertTrue(cp.check_licenses(SBOM, {"a:b": "MPL-2.0"}, bad, TODAY)[0])

    def test_high_fails_medium_warns(self):
        self.assertTrue(cp.check_vulns([{"id": "X", "package": "p", "severity": "HIGH"}], VP, TODAY)[0])
        errors, notes = cp.check_vulns([{"id": "X", "package": "p", "severity": "MODERATE"}], VP, TODAY)
        self.assertEqual((errors, len(notes)), ([], 1))

    def test_unknown_or_unrecognized_severity_fails_closed(self):
        for severity in ("UNKNOWN", "CRITICALISH", None):
            errors, _ = cp.check_vulns([{"id": "X", "package": "p", "severity": severity}], VP, TODAY)
            self.assertTrue(errors, severity)

    def test_suppression_requires_short_expiry(self):
        vulnerability = [{"id": "X", "package": "p", "severity": "HIGH"}]
        too_far = dict(VP, suppressions=[{"id": "X", "package": "p", "reason": "r", "owner": "o", "expires": "2027-12-01"}])
        self.assertTrue(cp.check_vulns(vulnerability, too_far, TODAY)[0])
        in_window = dict(VP, suppressions=[{"id": "X", "package": "p", "reason": "r", "owner": "o", "expires": "2027-01-15"}])
        self.assertEqual(cp.check_vulns(vulnerability, in_window, TODAY)[0], [])

    def test_duplicate_component_variants_are_reviewed_once(self):
        sbom = {"components": SBOM["components"] * 2}
        errors, _ = cp.check_licenses(sbom, {"a:b": "Apache-2.0"}, LP, TODAY)
        self.assertEqual(errors, [])

    def test_license_map_ignores_gradle_local_subprojects(self):
        sbom = {"metadata": {"component": {"bom-ref": "root"}}, "components": [
            {"type": "library", "bom-ref": "root", "group": "AuraGallery", "name": "AuraGallery"},
            {"type": "library", "bom-ref": "app", "group": "AuraGallery", "name": "app",
             "purl": "pkg:maven/AuraGallery/app@unspecified?project_path=%3Aapp"},
            {"type": "library", "bom-ref": "dep", "group": "com.example", "name": "real",
             "licenses": [{"license": {"id": "Apache-2.0"}}]},
        ]}
        self.assertEqual(lm.build(sbom), {"com.example:real": "Apache-2.0"})

    def test_license_map_extracts_only_unambiguous_spdx_ids(self):
        sbom = {
            "metadata": {"component": {"bom-ref": "root"}},
            "components": [
                {"type": "library", "bom-ref": "root", "group": "app", "name": "root"},
                {"type": "library", "group": "a", "name": "one",
                 "licenses": [{"license": {"id": "Apache-2.0"}}]},
                {"type": "library", "group": "a", "name": "two",
                 "licenses": [{"expression": "MIT OR Apache-2.0"}]},
                {"type": "library", "group": "a", "name": "three"},
            ],
        }
        self.assertEqual(lm.build(sbom), {
            "a:one": "Apache-2.0",
            "a:three": "UNKNOWN",
            "a:two": "EXPRESSION:MIT OR Apache-2.0",
        })

    def test_license_delta_checks_added_and_changed_components_only(self):
        base = {"metadata": {"component": {"bom-ref": "root"}}, "components": [
            {"type": "library", "bom-ref": "a", "group": "g", "name": "old"},
            {"type": "library", "bom-ref": "b", "group": "g", "name": "review"},
        ]}
        current = {"metadata": {"component": {"bom-ref": "root"}}, "components": [
            {"type": "library", "bom-ref": "a2", "group": "g", "name": "old"},
            {"type": "library", "bom-ref": "b2", "group": "g", "name": "review"},
            {"type": "library", "bom-ref": "c", "group": "g", "name": "new"},
        ]}
        delta_sbom, delta_map = cp._license_delta(
            current, base,
            {"g:old": "Apache-2.0", "g:review": "NAME:Vendor Terms", "g:new": "UNKNOWN"},
            {"g:old": "Apache-2.0", "g:review": "Apache-2.0"},
        )
        self.assertEqual({c["name"] for c in delta_sbom["components"]}, {"review", "new"})
        errors, _ = cp.check_licenses(delta_sbom, delta_map, LP, TODAY)
        self.assertEqual(len(errors), 2)

    def test_vulnerability_delta_ignores_existing_and_detects_new_or_upgraded(self):
        base = [
            {"id": "ADV-1", "package": "Maven:a@1", "severity": "MEDIUM"},
            {"id": "ADV-2", "package": "Maven:b@1", "severity": "HIGH"},
        ]
        current = base + [
            {"id": "ADV-3", "package": "Maven:c@2", "severity": "CRITICAL"},
            {"id": "ADV-1", "package": "Maven:a@1", "severity": "HIGH"},
        ]
        delta = cp._vulnerability_delta(current, base)
        self.assertEqual({(x["id"], x["severity"]) for x in delta}, {("ADV-3", "CRITICAL"), ("ADV-1", "HIGH")})
        self.assertTrue(cp.check_vulns(delta, VP, TODAY)[0])

    def test_osv_adapter_preserves_unknown_severity_and_moderate(self):
        report = {"results": [{"source": {"path": "bom.json"}, "packages": [
            {"package": {"name": "a:b", "version": "1.0", "ecosystem": "Maven"},
             "vulnerabilities": [
                 {"id": "ADV-1", "database_specific": {"severity": "MODERATE"}},
                 {"id": "ADV-2"},
             ]},
        ]}]}
        records = osv.build(report)
        self.assertEqual([r["severity"] for r in records], ["MEDIUM", "UNKNOWN"])
        self.assertEqual(records[0]["package"], "Maven:a:b@1.0")

    def test_declared_sbom_repo_catalog(self):
        bom = g.build(ROOT / "gradle/libs.versions.toml", "sha", True)
        names = {component["name"] for component in bom["components"]}
        self.assertIn("okhttp", names)
        self.assertEqual(bom["bomFormat"], "CycloneDX")
        self.assertEqual(bom, g.build(ROOT / "gradle/libs.versions.toml", "sha", True))

    def test_verification_metadata_restore_checks_archive_and_payload(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            archive = root / "metadata.xml.gz"
            output = root / "gradle/verification-metadata.xml"
            payload = b"<verification-metadata>approved</verification-metadata>"
            with gzip.open(archive, "wb") as stream:
                stream.write(payload)
            archive_hash = vm.sha256_file(archive)
            metadata_hash = __import__("hashlib").sha256(payload).hexdigest()
            original_archive_hash = vm.ARCHIVE_SHA256
            original_metadata_hash = vm.METADATA_SHA256
            original_size = vm.METADATA_SIZE
            try:
                vm.ARCHIVE_SHA256 = archive_hash
                vm.METADATA_SHA256 = metadata_hash
                vm.METADATA_SIZE = len(payload)
                vm.restore(archive, output)
                self.assertEqual(output.read_bytes(), payload)
                archive.write_bytes(b"tampered")
                with self.assertRaisesRegex(ValueError, "archive SHA-256 mismatch"):
                    vm.restore(archive, output)
            finally:
                vm.ARCHIVE_SHA256 = original_archive_hash
                vm.METADATA_SHA256 = original_metadata_hash
                vm.METADATA_SIZE = original_size


if __name__ == "__main__":
    unittest.main()
