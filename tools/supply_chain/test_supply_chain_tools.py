#!/usr/bin/env python3
import gzip
import json
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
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

    def test_gradle_dependency_locking_covers_android_runtime_versions(self):
        build = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn("dependencyLocking {", build)
        self.assertIn("lockAllConfigurations()", build)

        lockfile = ROOT / "app/gradle.lockfile"
        self.assertTrue(lockfile.is_file(), "app Gradle dependency lockfile must be committed")
        entries = {
            line.split("=", 1)[0]: line.split("=", 1)[1]
            for line in lockfile.read_text(encoding="utf-8").splitlines()
            if line and not line.startswith("#") and "=" in line
        }
        guava = "com.google.guava:guava:33.7.2-android"
        protobuf = "com.google.protobuf:protobuf-javalite:4.27.5"
        self.assertIn(guava, entries)
        self.assertIn(protobuf, entries)
        self.assertIn("releaseRuntimeClasspath", entries[guava])
        self.assertIn("releaseRuntimeClasspath", entries[protobuf])

        settings_lockfile = ROOT / "settings-gradle.lockfile"
        self.assertTrue(settings_lockfile.is_file(), "Gradle settings lock state must be committed")

    def test_host_android_test_platform_locks_use_patched_netty(self):
        build = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('name.startsWith("_internal-unified-test-platform-")', build)
        self.assertIn('useVersion("4.1.137.Final")', build)

        lockfile = ROOT / "app/gradle.lockfile"
        entries = [
            line.split("=", 1)
            for line in lockfile.read_text(encoding="utf-8").splitlines()
            if line.startswith("io.netty:")
        ]
        self.assertEqual(len(entries), 11)
        for coordinate, configurations in entries:
            self.assertTrue(coordinate.endswith(":4.1.137.Final"), coordinate)
            self.assertTrue(
                all(name.startswith("_internal-unified-test-platform-")
                    for name in configurations.split(",")),
                configurations,
            )

    def test_verification_metadata_covers_artifacts_seen_on_ci_runners(self):
        namespace = {"gradle": "https://schema.gradle.org/dependency-verification"}
        with gzip.open(ROOT / "gradle/verification-metadata.xml.gz", "rb") as metadata:
            root = ET.parse(metadata).getroot()
        recorded = {}
        for artifact in root.findall(".//gradle:artifact", namespace):
            checksum = artifact.find("gradle:sha256", namespace)
            if artifact.attrib.get("name") and checksum is not None:
                recorded[artifact.attrib["name"]] = checksum.attrib["value"]
        required = {
            "guava-parent-33.0.0-jre.pom": "040cc88c680b413d70ba9fc8371b36093021b10996aa3598621de767d418229a",
            "guava-parent-33.7.1-jre.pom": "4015e615a5674755c88d8112d8bbd763e8afde561be76c6790699edb5d5608f5",
            "jackson-base-2.22.1.pom": "3f5f597c7474d90fe27060477f243b804bec705dc60feca4de27ca326386448a",
            "jackson-base-2.22.3.pom": "1991ff35885b389eb29c23ae318c8eca66562915205bdeea53c722a5bd1b3bcb",
            "jackson-bom-2.22.1.pom": "b366aa5fd26958e2308a4807e5d42b14706b001b3ccbf138e31b8698dc0ac0ec",
            "jackson-dataformats-text-2.22.1.pom": "8168041b51313716c4fdaaa046376b0efee78b1c42ce73a2a5d1c4af8a1ba0b6",
            "jackson-dataformats-text-2.22.3.pom": "8cf73665c9bd9ff974349bf1579ec0a7fab1c0e96ef9e71e3399984e704e112f",
            "junit-bom-5.10.1.module": "21b0afcfffe2ecb3770f5eb00ae7a19feaee94e771fa3918173850dae78067b7",
            "junit-bom-5.14.3.module": "f25c40bfa52c8b7b425d576a88f310f6432616d62ba5893203fa27dfbc9f025e",
            "junit-bom-5.14.4.module": "8a5e98d131de7d7aadb1ee88bfd86d66e62a7c2e2a4074a3b2498b03d236eb64",
            "junit-bom-6.1.3.module": "9f5d57dadcfa07f7b38efcfb22b052ece188922a1df76b5a98e44a1df7a7701b",
            "aapt2-8.13.2-14304508-linux.jar": "839609d6d776d6dd60a02aa577d97193ce3e650cf1deaabf062321e23bbd6bf6",
            "aapt2-8.13.2-14304508.pom": "7e085634f503d42a4f3ea14488c25d4a573914db23c64a5a05a0c5c186c93112",
            "kotlinx-coroutines-bom-1.10.2.pom": "faf0c6538e53ddc0499a63664d8e763c216580b2e18e722ccbdf1b431a6afe26",
            "kotlinx-coroutines-bom-1.6.4.pom": "ab2614855fba66aa8a42514dbe3d5a884315ffe1ed63f5932e710a8006245ce1",
            "guava-33.7.2-android.jar": "b949fe975a32421c1a2633c07a4f1578b462f2f467668aa0a4023c5ff7c4a808",
            "guava-33.7.2-android.module": "95696fe70d074292b62bc730168a37925aff88add17d3ef028ec774dd9cd8836",
            "guava-33.7.2-android.pom": "f7f6481d044bb0c3fd94f8be74a703c61dce54bc5d6c84bdcec9c1d9bfa27f1d",
            "guava-parent-33.7.2-android.pom": "336126e77147a7bb849750b972f53870577b7427e0ff37d68aca1d1a728a6eb2",
            "protobuf-bom-4.27.5.pom": "81dac9f71d29d1ab8494c5290d36f150a184bbd4585aa935593833b96cb622d9",
            "protobuf-javalite-4.27.5.jar": "210b5eb69f95a5d2985001dce8535e2f0084a365ff73429c28189d14c9baea8b",
            "protobuf-javalite-4.27.5.pom": "6688e3e3ef887f2265e5900960be96fb4349d066643096beeb4972f9957bf884",
            "protobuf-parent-4.27.5.pom": "6459001fb7ead59235c1e74d9a6ebb8f418d26d6a46de6f2e7241f124fc57a03",
        }
        for filename, expected_sha256 in required.items():
            with self.subTest(artifact=filename):
                self.assertEqual(recorded.get(filename), expected_sha256)

        netty_modules = {
            line.split(":", 2)[1]
            for line in (ROOT / "app/gradle.lockfile").read_text(encoding="utf-8").splitlines()
            if line.startswith("io.netty:")
        }
        for module in netty_modules:
            for extension in ("jar", "pom"):
                artifact = f"{module}-4.1.137.Final.{extension}"
                with self.subTest(artifact=artifact):
                    self.assertRegex(recorded.get(artifact, ""), r"^[0-9a-f]{64}$")
        self.assertEqual(
            recorded.get("netty-parent-4.1.137.Final.pom"),
            "27e3f74480fdc4bff6469ab9e9983f4a1e42fa1589a37e13b5ec290e2a913e6b",
        )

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

    def test_checked_in_verification_metadata_matches_restore_pins(self):
        archive = ROOT / "gradle/verification-metadata.xml.gz"
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "verification-metadata.xml"
            vm.restore(archive, output)
            restored = output.read_bytes()
        self.assertEqual(len(restored), vm.METADATA_SIZE)
        self.assertEqual(__import__("hashlib").sha256(restored).hexdigest(), vm.METADATA_SHA256)


if __name__ == "__main__":
    unittest.main()
