# Supply-chain hardening (AURA-12)

**Original inspection source:** `samredwings/Aura-AI-Gallery` `main` at `29953a6c27807a91d6b4582ae890ca3d8de661e5`, inspected 23 December 2026; this is historical provenance for the initial inventory. AURA-11/AURA-12 controls were initially merged through PR [#27](https://github.com/samredwings/Aura-AI-Gallery/pull/27). The current audited code checkpoint is `58917fe3d085005f645bc97b9db978df3327fcc5`, merge commit for PR [#31](https://github.com/samredwings/Aura-AI-Gallery/pull/31). Exact-SHA Android verification [run #1000](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52233484215) and supply-chain [run #1000](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52233484345) passed.

Labels: **Finding** = observed in source or a real scanner/build result; **Implemented** = script/config/report exists in the repository; **Locally verified** = command was actually run in an isolated checkout; **External/CI pending** = a GitHub Actions or external/device acceptance gate has not yet completed.

## Current main integration and verification — 29 December 2026

The AURA-12 controls were initially integrated on `main` at `279c326cc26be91660c98c2781c697b60b45fc00` (PR #27). The current audited code checkpoint is `58917fe3d085005f645bc97b9db978df3327fcc5` (PR #31). On that exact SHA, Android verification [run #1000](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52233484215) passed the main `verify` job, including API 35 instrumentation, and the API 33, 34 and 36 instrumentation jobs. Supply-chain run [#1000](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52233484345) passed policy/evidence tooling, strict dependency verification, resolved CycloneDX SBOM generation, license extraction, OSV scanning and evidence upload. The artifact is `aura-supply-chain-evidence-287`.

The merged main OSV inventory contains 84 package/version records (2 CRITICAL, 38 HIGH, 40 MEDIUM and 4 LOW). It remains a baseline finding set, not a statement that all affected dependencies ship in the APK or are runtime reachable. The two critical Netty records were confined to host-side Android test-platform configurations. Those configurations now resolve Netty 4.1.137.Final, the patched version for GHSA-c4c3-7fpv-j4q5, and the checked-in app lockfile and strict verification metadata reflect that resolution. The exact-SHA supply-chain run #279 remains historical baseline evidence; run #52177442132 passed the corrected supply-chain graph and policy checks on merge commit c12f854.
The historical aggregate inventory recorded for the initial AURA-11/AURA-12 integration contained 84 package/version records (2 CRITICAL, 38 HIGH, 40 MEDIUM and 4 LOW). That is historical baseline data, not the current scan. The normalized findings in the exact-main evidence artifact `aura-supply-chain-evidence-287` for `58917fe` contain five HIGH package/version records across two unique advisories: `com.google.protobuf:protobuf-java@3.24.4` and `protobuf-kotlin@3.24.4` (`GHSA-735f-pc8j-v9w8`, CVE-2024-7254), plus `com.google.guava:guava` versions `32.0.1-jre`, `33.2.1-jre` and `33.3.1-jre` (`GHSA-xxph-c9ww-hj94`, CVE-2026-102554). The normalized current result contains zero CRITICAL records. Earlier critical Netty records do not appear after host-side configurations were updated to Netty 4.1.137.Final. These findings are from the aggregate resolved SBOM; they do not establish that each component ships in the APK or is runtime reachable. The selected release runtime remains pinned to Guava `33.7.2-android` and protobuf-javalite `4.27.5`. A lockfile scope assessment below shows the older flagged Guava/protobuf versions are confined to build/test-tool configurations and absent from `releaseCompileClasspath` and `releaseRuntimeClasspath`; final packaged APK/AAB confirmation and toolchain remediation remain open. The current push event's PR-base comparison and introduced-dependency review steps are skipped by design; review those PR-only gates on pull-request runs.


## Release-configuration scope assessment — 29 December 2026

A follow-up inspection of `app/gradle.lockfile` at audited Android source checkpoint `58917fe` narrows the five normalized HIGH records to build/test tooling configurations:

- `com.google.guava:guava:32.0.1-jre` and `33.3.1-jre` appear only in `_internal-unified-test-platform-*` configurations.
- `com.google.guava:guava:33.2.1-jre` appears only in `_agp_internal_javaPreCompile*`, KSP processor and Hilt annotation-processor configurations.
- `com.google.protobuf:protobuf-java:3.24.4` and `protobuf-kotlin:3.24.4` appear only in `_internal-unified-test-platform-*` configurations.
- None of those five exact flagged coordinates is assigned to `releaseCompileClasspath` or `releaseRuntimeClasspath` in the checked-in app lockfile. The release runtime lock entries instead include Guava `33.7.2-android` and protobuf-javalite `4.27.5`; `app/build.gradle.kts` declares implementation constraints for those runtime coordinates.

This supports classifying the five current OSV records as build/test-tool dependency findings rather than evidence that those vulnerable coordinates are shipped in the Android app runtime. The scanner results are not suppressed or considered fixed: build/test tooling can still be exposed during CI/development, and a final packaged APK/AAB component check should confirm the release artifact contents after stable signing.

## Repository and toolchain findings

| Area | Observed value | Assessment |
|---|---|---|
| Gradle wrapper | 8.13 | Compatible with the repository's tested JDK 21 build. |
| Android Gradle Plugin | 8.13.2 | Current repository declaration. |
| Kotlin / KSP | 2.3.20 / 2.3.12 | Current repository declarations. |
| Room | 2.8.5 | Current repository declaration; database schema is v21. |
| Android SDK | compile/target 36 | Current app configuration. |
| Native toolchain | NDK 30.0.16248370; CMake 3.22.1 | Explicit app configuration. |
| Java | JDK 21 in CI; bytecode target 17 | Confirmed by current workflow/build configuration. |
| Dependency repositories | `google()`, `mavenCentral()`; plugin repos include Gradle Plugin Portal | Repositories are centralized in settings. |
| Extra R8 source | `com.android.tools:r8:9.1.29` from Google's R8 release Maven URL in `settings.gradle.kts` | Buildscript classpath is outside the standard project dependency graph; it needs explicit artifact verification. |
| Lockfiles | `app/gradle.lockfile` and `settings-gradle.lockfile` generated on 24 December 2026; host-side Netty lock entries updated afterward | All app configurations are locked; strict Android and CycloneDX validation passed on the original integration. |
| Existing Actions controls | `contents: read` at workflow level; release job scopes `contents: write`; third-party actions use full SHA refs | Preserved; new workflow pins all new action references. |

`app/build.gradle.kts` downloads the NCNN archive and the local model assets during build. Those inputs are checked against SHA-256 values in the existing build script. The SFace model URL references a moving `resolve/main` ref, but the checksum causes changed content to fail rather than be silently accepted. This is integrity protection, not publisher identity verification.

## Implemented/verified controls

### 1. Gradle dependency verification

**Implemented candidate:** `gradle/verification-metadata.xml` uses SHA-256 checksums for the repository's resolved dependency graph, including the R8 9.1.29 JAR and POM. The file contains no ignored signing keys. It was generated by Gradle in an isolated checkout from downloaded artifacts; because some upstream artifacts are unsigned or do not expose retrievable PGP keys, the file uses SHA-256 rather than claiming signature verification. The first checksum generation is a trust-on-first-use event over the configured HTTPS repositories, so changes to the pinned repository URLs or verification metadata require review.

**Commands actually run against source SHA `29953a6c27807a91d6b4582ae890ca3d8de661e5`:**

```bash
./gradlew --no-daemon --write-verification-metadata sha256 \
  --stacktrace :app:check :app:testDebugUnitTest :app:lint :app:verifyRoborazziDebug

./gradlew --no-daemon --dependency-verification=strict \
  --stacktrace :app:check :app:testDebugUnitTest :app:lint :app:verifyRoborazziDebug

./gradlew --no-daemon --dependency-verification=strict \
  --init-script /tmp/cyclonedx.init.gradle.kts cyclonedxBom
```

All three commands completed successfully; the strict app validation reported `BUILD SUCCESSFUL` (91 actionable tasks, first full run 5m18s; strict repeat 15s with tasks up-to-date). The strict resolved-SBOM task also completed successfully. The same generate-then-strict sequence was tested on the previous application base SHA `2519e61a77f90cac4f5a01c7e3f29ac965e5d798` in a separate worktree, and its CycloneDX task passed both steps. This validates the exercised app check/lint/unit/visual and current/base SBOM task graphs, not every future configuration or a signed release workflow.

### 2. Resolved-graph CycloneDX SBOM

**Implemented candidate:** `tools/supply_chain/cyclonedx.init.gradle.kts` loads CycloneDX Gradle plugin 3.6.1 without adding it to the app's runtime graph. The plugin emits CycloneDX JSON/XML under `build/reports/cyclonedx/`.

**Locally verified:**

```bash
./gradlew --no-daemon --init-script tools/supply_chain/cyclonedx.init.gradle.kts cyclonedxBom
./gradlew --no-daemon --dependency-verification=strict \
  --init-script tools/supply_chain/cyclonedx.init.gradle.kts cyclonedxBom
```

Both completed successfully on Gradle 8.13/JDK 21. The JSON SBOM was CycloneDX 1.6 with **464 components**, including the local `:app` project component. The license extraction excludes Gradle local project PURLs (`project_path=...`) so the app itself is not misclassified as a third-party dependency.

### 3. Exact-SBOM vulnerability scan (baseline finding, not release clearance)

OSV-Scanner **2.8.1** was built from the pinned upstream source commit `1ee9155198d8701459969e99cf07c9520a7f2111` (the v2.8.1 release commit) and run against that generated SBOM. This local research run used Go auto-toolchain selection; the merged GitHub workflow downloads the official Linux release binary and verifies it against the release `SHA256SUMS` file:

```bash
osv-scanner scan --format json -L build/reports/cyclonedx/bom.json \
  > build/reports/osv/current-raw.json
```

**Main-branch aggregate scan at the original integration SHA:** 84 package/version vulnerability records, 42 unique advisory IDs; severity records: 2 CRITICAL, 38 HIGH, 40 MEDIUM and 4 LOW. The two CRITICAL records were GHSA-c4c3-7fpv-j4q5 for `io.netty:netty-handler` versions 4.1.93.Final and 4.1.110.Final in host-side Android test-platform configurations. A follow-up resolution rule upgrades Netty across those configurations to 4.1.137.Final and the lockfile records the patched modules. The aggregate scan has not yet been regenerated for this follow-up change; use the original SHA's workflow artifact only as historical evidence.

**Release-runtime fixes applied:** `releaseRuntimeClasspath` now resolves `com.google.guava:guava:33.7.2-android` (instead of 33.5.0-android) and `com.google.protobuf:protobuf-javalite:4.27.5` (instead of 4.26.1). These are the patched releases for CVE-2026-102554 and CVE-2024-7254 respectively. The Guava advisory remains visible in the aggregate SBOM for older `*-jre` versions 32.0.1, 33.2.1 and 33.3.1; the protobuf advisory remains for `protobuf-java` and `protobuf-kotlin` 3.24.4. `dependencyInsight` confirmed those are not the selected Guava/protobuf-javalite coordinates on Aura's release runtime graph. They remain build/test/other-configuration triage, not a claim that the full aggregate SBOM is vulnerability-free.

This scan is a real finding for the **resolved aggregate SBOM at the stated SHA**, not proof that every affected component ships in the production APK or is reachable at runtime. The CycloneDX plugin scans resolvable Gradle configurations, including compile/test/build tooling dependencies. Triage each component's configuration, variant, transitive path and runtime reachability before selecting a fix. Do not suppress baseline results just to make a workflow green.

**PR policy:** the workflow generates a base-commit SBOM/scan and compares it with the candidate. New advisory/package/severity tuples and new/changed license components are checked against policy. Existing baseline findings are reported as evidence but do not block unrelated PRs. A severity escalation is treated as a new tuple. Main/scheduled scans remain visible in artifacts and summaries; a baseline full scan is not silently converted into an all-build blocker.

### 4. License extraction and policy

The resolved SBOM produced 389 unique third-party Maven coordinates in the extracted license map. Major observed identifiers include Apache-2.0, MIT and BSD-3-Clause. Several components report license names rather than SPDX identifiers, including Google Play Services/Android SDK, ML Kit, Play Core and Bouncy Castle terms; there are also expression/multiple/unknown entries. The policy does not guess a license from a package name.

- `config/license-policy.json` allows a narrow list of SPDX identifiers.
- Denied licenses fail without an exception.
- Unknown, named, expression or other non-allowlisted metadata requires an exception with component coordinate, reviewer/owner, reason and expiry (maximum 365 days).
- The dependency-review action separately checks new PR dependency licenses against SPDX allowlist values. This is a second check, not a substitute for reviewing named vendor terms.
- The current exception list is empty. No existing unresolved license was silently approved.

### 5. Vulnerability policy

`tools/supply_chain/normalize_osv_scan.py` converts OSV-Scanner v2 JSON into a stable record list; `MODERATE` is normalized to `MEDIUM`, while missing/unrecognized severity becomes `UNKNOWN` and fails closed. `tools/supply_chain/check_policies.py` fails new CRITICAL/HIGH records, reports MEDIUM/LOW, and requires suppressions to include owner, reason and expiry within 90 days. Suppressions are currently empty.

### 6. GitHub Actions dependency review and artifacts

`.github/workflows/supply-chain.yml` is a separate workflow; `.github/workflows/android.yml` and `release.yml` are not changed. The new workflow:

- uses `contents: read`; the PR dependency-review job has only `pull-requests: read` in addition;
- runs GitHub Dependency Review Action v5.0.0 from its full, verified commit SHA;
- runs unit tests for supply-chain/evidence/action-pin tooling;
- builds the resolved SBOM, extracts license metadata, scans with OSV-Scanner 2.8.1 after SHA-256 checksum verification, and evaluates PR deltas;
- publishes sanitized SBOM/license/scan artifacts for review, not signing files, mappings, tokens or private media.

The full action set is checked by the existing `tools/test_workflow_action_pins.py`. New actions in this workflow use immutable 40-character commit SHAs.

## Dependency locking — implemented on 24 December 2026

The app module now enables `dependencyLocking { lockAllConfigurations() }` and commits Gradle-generated `app/gradle.lockfile` plus `settings-gradle.lockfile`. The app lock state covers Android debug/release, unit/instrumentation tests, KSP/Hilt processor paths and Android tooling configurations observed during the full dependency report. The release runtime lock entries pin Guava `33.7.2-android` and protobuf-javalite `4.27.5`; aggregate SBOM-only Netty coordinates remain confined to Android test-platform tooling configurations in the generated lockfile, not the app release runtime classpath.

Strict validation on the exact working tree passed `:app:check`, debug/release unit tests, lint, Roborazzi visual verification, universal debug APK, minified release APK and AAB assembly using the generated locks and SHA-256 verification metadata. The strict CycloneDX `cyclonedxBom` task also passed with the pinned init script. The pluginManagement/buildscript R8 classpath is not governed by project dependency locking; the existing SHA-256 verification metadata remains necessary for that classpath. New or changed dependency graphs must regenerate and review the lockfiles with `--write-locks`, then pass exact-SHA CI.

## Primary sources checked on 23 December 2026

| Primary source | Claim used |
|---|---|
| [Gradle dependency verification](https://docs.gradle.org/current/userguide/dependency_verification.html) | Verification metadata records artifact checksums/signatures and enables verification when present; checksum metadata can be generated by Gradle. Checksums verify integrity, not publisher authenticity. |
| [Gradle dependency locking](https://docs.gradle.org/8.13/userguide/dependency_locking.html) | Locking pins resolved project dependency versions; buildscript/plugin classpaths need separate consideration. |
| [CycloneDX Gradle plugin 3.6.1](https://plugins.gradle.org/plugin/org.cyclonedx.bom/3.6.1) and [plugin README](https://github.com/CycloneDX/cyclonedx-gradle-plugin/tree/cyclonedx-gradle-plugin-3.6.1) | Plugin version and supported Gradle/JVM range; `cyclonedxBom` creates aggregate SBOM output. |
| [OSV-Scanner v2.8.1 release](https://github.com/google/osv-scanner/releases/tag/v2.8.1) and [usage documentation](https://google.github.io/osv-scanner/usage/scan-source) | Scanner release, supported SBOM input and CLI invocation. |
| [Dependency Review Action v5.0.0](https://github.com/actions/dependency-review-action/releases/tag/v5.0.0) and [configuration README](https://github.com/actions/dependency-review-action/tree/v5.0.0) | Full SHA-pinned action release and supported severity/license settings. |
| [SPDX License List](https://spdx.org/licenses/) | Canonical SPDX identifiers used by the allowlist. |
| [GitHub Actions security hardening](https://docs.github.com/en/actions/security-for-github-actions/security-guides/security-hardening-for-github-actions) | Full-length commit SHA pinning and least-privilege workflow permissions. |
| [Guava GHSA-xxph-c9ww-hj94 / CVE-2026-102554](https://github.com/advisories/GHSA-xxph-c9ww-hj94) | Guava Android versions before 33.7.2-android are affected; 33.7.2-android is the patched runtime release. |
| [Protobuf GHSA-735f-pc8j-v9w8 / CVE-2024-7254](https://github.com/advisories/GHSA-735f-pc8j-v9w8) | protobuf-javalite 4.x versions before 4.27.5 are affected; 4.27.5 is patched. |

## Current gate matrix

| Item | State |
|---|---|
| Dependency inventory/source inspection | completed at source SHA `29953a6c...` |
| CycloneDX plugin compatibility and resolved SBOM | locally verified; 464 components |
| OSV scan against exact SBOM | locally executed; findings recorded above; triage open |
| License-map extraction | locally executed; named/unknown metadata requires review |
| Gradle SHA-256 verification metadata | generated; strict app checks and strict SBOM task passed locally |
| Gradle dependency locking | implemented for all app configurations; strict Android and CycloneDX validation passed in exact-SHA CI on `58917fe` (runs #52233484215 and #52233484345) |
| Policy/evidence/gfxinfo unit tests | passed in the exact-SHA supply-chain run #52233484345 |
| GitHub dependency-review and new workflow | push scan and evidence upload passed in run #52233484345; PR-specific dependency delta/review steps are exercised on pull-request events, not by this push run |
| Signed release, SBOM attestation/provenance | not run; external/release-owner gate |

**No production Android source, Room schema, provider implementation, existing Android workflow or signed-release configuration was edited for AURA-11/AURA-12.**


## 31 December 2026 — direct-main delta enforcement

The 29 December reconciliation described the base-SBOM comparison as skipped on push events. The workflow now checks out `github.event.before` on direct main pushes, generates the base resolved CycloneDX SBOM and OSV scan, and applies the existing dependency/license/vulnerability delta policy against the new commit. Run [#311](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/52900612477) on workflow-fix commit `c5901773` completed successfully. The prior-commit checkout, base SBOM/OSV scan, direct-push dependency/vulnerability delta policy and evidence upload all passed. The separate GitHub Dependency Review job was skipped because this was a push event; the custom base-versus-head policy step did run and pass. The newest documentation-only head has another supply-chain run in progress; its exact-head result is tracked in the current audit.
