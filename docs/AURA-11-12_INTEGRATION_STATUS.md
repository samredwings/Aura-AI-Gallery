# AURA-11 / AURA-12 integration status

**Date:** 24 December 2026
**Repository:** `samredwings/Aura-AI-Gallery`
**AURA-11/AURA-12 integration commit:** `279c326cc26be91660c98c2781c697b60b45fc00`
**Scope:** Perplexity handoff AURA-11 and AURA-12 plus the 24 December dependency-locking follow-up. The AURA-11/AURA-12 integration was merged by PR [#27](https://github.com/samredwings/Aura-AI-Gallery/pull/27) at `279c326cc26be91660c98c2781c697b60b45fc00`; Android run [#719](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51402161991) and supply-chain run [#9](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51402162035) passed on that historical integration SHA. The pre-lock follow-up base `8615f3c438ef8f6e86d3ead9633570d12d81510e` has Android run [#817](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51479571537) pending and supply-chain run [#107](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51479571468) passed. The generated 423,255-byte `gradle/verification-metadata.xml` is stored compressed at `gradle/verification-metadata.xml.gz`; a helper verifies the archive and restored XML SHA-256 before strict Gradle tasks.

## Summary

- AURA-11: the physical-device acceptance protocol, device snapshot capture, raw gfxinfo framestats percentile analyzer, evidence schema and strict evidence validator are merged. Their automated tests passed in supply-chain run #9. Physical-device and other external acceptance remain **not run**.
- AURA-12: strict Gradle dependency verification metadata, resolved CycloneDX SBOM generation, OSV scanning, conservative license map, delta-aware policy checks and the least-privilege dependency workflow are merged. Gradle dependency locking is now enabled for all app configurations with generated app/settings lockfiles; strict Android and CycloneDX local validation passed on the follow-up working tree. The aggregate scan still reports 84 package/version findings requiring configuration and reachability triage.
- PR #27 also updates Android CI with a checksum-verified retry for the pinned SFace model fetch and updates Room schema verification/upload from v20 to v21.
- No API token, keystore, signing credential, R8 mapping or private user media is included.

## Merged-main verification — 24 December 2026

| Gate | Exact source | Result |
|---|---|---|
| Android verification run [#719](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51402161991) | `279c326cc26be91660c98c2781c697b60b45fc00` | Passed: compile/test/lint, Roborazzi baselines, APK/AAB checks, Room v7/v15/v18/v19/v20/v21 checks, API 35 Room migration instrumentation, API 34 instrumentation and API 36 instrumentation. |
| Supply-chain run [#9](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51402162035) | `279c326cc26be91660c98c2781c697b60b45fc00` | Passed: supply-chain/evidence/action-pin tests, strict Gradle verification, CycloneDX SBOM generation, license extraction, OSV scan and artifact upload. |

The main-branch OSV scan normalized **84 package/version records** (2 CRITICAL, 38 HIGH, 40 MEDIUM and 4 LOW). This is an aggregate dependency-configuration inventory, not proof that each finding is packaged in the release APK or reachable at runtime. The two CRITICAL records are GHSA-c4c3-7fpv-j4q5 for `io.netty:netty-handler` 4.1.93.Final and 4.1.110.Final. Keep the finding list visible and complete component/configuration/variant/dependency-path/packaging/reachability triage; do not suppress findings merely to make CI green.

## Exact local verification results

Environment: isolated clone of the public repository at source SHA `29953a6c...`, Linux x86_64, Temurin JDK 21.0.13, Gradle 8.13, Android SDK toolchain available.

| Command / check | Result |
|---|---|
| `./gradlew --version` | passed; Gradle 8.13/JDK21 |
| `./gradlew --init-script /tmp/cyclonedx.init.gradle.kts cyclonedxBom` | passed; CycloneDX 1.6 SBOM, 464 components |
| OSV-Scanner 2.8.1 on `bom.json` | executed; 84 findings (2 critical, 38 high, 40 medium, 4 low); scanner exit 1 because findings were present |
| Gradle metadata generation plus `:app:check :app:testDebugUnitTest :app:lint :app:verifyRoborazziDebug` | passed; candidate verification metadata generated |
| Same four Gradle tasks with `--dependency-verification=strict` | passed; `BUILD SUCCESSFUL` |
| `cyclonedxBom` with `--dependency-verification=strict` and the pinned init script | passed on current SHA and separate base SHA `2519e61...` |
| Supply-chain policy unit tests | 16 passed, including CI metadata completeness and archive restore tests |
| Evidence validator/device-snapshot unit tests | 15 passed |
| gfxinfo frame-stats parser tests | 5 passed |
| Workflow action-pin test | 3 candidate harness tests passed; the new workflow invokes the complete repository-wide pin guard in CI after integration |

The first strict Android validation attempt exposed missing checksums for AAPT2 and KSP/coroutines artifacts in detached configurations. The metadata was regenerated by executing the Android verification task graph; the strict rerun passed. This is why the metadata was not generated from `help` alone. The compressed archive and restored XML are both digest-pinned; CI restores it before strict tasks.

## CI metadata reconciliation — 23 December 2026

The PR #27 GitHub Actions runs exposed missing metadata-only records for Guava parent POMs, Jackson parent/BOM/dataformats POMs, JUnit BOM module descriptors, the Android AAPT2 JAR/POM, and kotlinx-coroutines BOM POMs 1.10.2 and 1.6.4. These came from KSP/AGP detached configurations, the CycloneDX init-script classpath and Android's unified test-platform configuration. The final metadata was regenerated from the exact `:app:cyclonedxDirectBom` / `cyclonedxBom` task graph in a clean Gradle cache; hashes were resolved from downloaded artifacts and strict verification remains enabled.

The restored XML is now 423,255 bytes and the compressed archive is pinned by `restore_gradle_verification_metadata.py`. The supply-chain regression test asserts all 22 CI-observed artifact hashes, including the two coroutines BOMs, Guava 33.7.2 Android artifacts/POM, and protobuf 4.27.5 artifacts/POM; it reads the compressed archive directly and does not depend on workflow step ordering. Clean-cache strict validation passed for `:app:check`, `:app:testDebugUnitTest`, `:app:lint`, `:app:verifyRoborazziDebug`, `:app:compileDebugAndroidTestKotlin`, `:app:cyclonedxDirectBom`, and `cyclonedxBom`. Separate strict runs also passed `:app:assembleDebug`, `:app:assembleRelease`, and `:app:bundleRelease`. The follow-on exact-head Android and supply-chain checks on predecessor `a09cce0` passed. The authoritative post-merge evidence is the exact-main Android run #719 and supply-chain run #9 recorded above.

The Android publisher instrumentation fixture lookup was corrected: the MP4 test asset lives in the instrumentation APK, so the test now opens it through `InstrumentationRegistry.getInstrumentation().context` rather than the target app context. The hosted API 35 Room/migration emulator job completed 87/87 tests with zero failures; API 34 and API 36 matrix jobs each completed 87/87 tests with zero failures. The instrumentation diagnostics parser was also corrected so the substring `Message:` in a passing test name cannot be mistaken for a UTP error field.

## Vulnerability scan interpretation

The updated aggregate SBOM contains 84 OSV package/version records (2 CRITICAL, 38 HIGH, 40 MEDIUM and 4 LOW). Aura’s release runtime now selects Guava `33.7.2-android` and protobuf-javalite `4.27.5`, remediating the runtime versions affected by CVE-2026-102554 and CVE-2024-7254. The aggregate SBOM still reports older Guava JRE and protobuf full/Kotlin artifacts in other configurations; they are not selected on `releaseRuntimeClasspath` and remain separate reachability triage. The two CRITICAL records remain GHSA-c4c3-7fpv-j4q5 for `io.netty:netty-handler` 4.1.93.Final and 4.1.110.Final. The report must be triaged by configuration, variant, dependency path, packaging and runtime reachability. No suppression was added.

The workflow deliberately treats the current main findings as baseline evidence. For a PR, it scans both base and candidate SBOMs and fails only on new/escalated critical/high findings or unapproved new/changed license metadata. This avoids blocking unrelated changes on pre-existing findings while keeping the baseline visible.

## Files in the candidate integration

| Area | Paths |
|---|---|
| Supply-chain workflow and policy | `.github/workflows/supply-chain.yml`, `config/license-policy.json`, `config/vulnerability-policy.json` |
| Gradle verification | `gradle/verification-metadata.xml.gz`, `tools/supply_chain/restore_gradle_verification_metadata.py` |
| SBOM, license and vulnerability tools | `tools/supply_chain/*.py`, `tools/supply_chain/cyclonedx.init.gradle.kts` |
| AURA-11 acceptance tooling | `tools/acceptance/capture_device_snapshot.py`, `analyze_gfxinfo_framestats.py`, validators, tests and `evidence.schema.json` |
| Operator evidence | `evidence/EVIDENCE_TEMPLATE.json` |
| Reports | `docs/DEVICE_ACCEPTANCE_PLAN.md`, `docs/SUPPLY_CHAIN_HARDENING.md`, this status report |

## Still open / external

1. Physical PERF-01 trials on supported ARM64 hardware, three trial sets with >=1,000 media items, all raw FrameMetrics/gfxinfo/memory/thermal data.
2. MEM-01..04; API33/34/36 permission acceptance; local Agent approval/restart tests.
3. Live Hugging Face image/video; live Colab GPU; ONNX outbound traffic capture.
4. TalkBack/accessibility; install/update; encrypted backup/restore on a second device.
5. Signed APK/AAB verification with the authorized release key owner; R8 mapping remains private.
6. Gradle dependency locking is now implemented for all app configurations; generated app/settings lockfiles passed strict local Android and CycloneDX validation. Exact-SHA GitHub CI for this follow-up is pending.
7. Exact-main Android run #719 and supply-chain run #9 passed on merged SHA `279c326cc26be91660c98c2781c697b60b45fc00`; continue to require exact-SHA CI after each later main commit.

## Integration constraint

The integration policy keeps `main` as the single integration branch and requires an exact source SHA plus its own GitHub Actions run after each accepted wave. This AURA-11/AURA-12 wave is merged on `main` at `279c326cc26be91660c98c2781c697b60b45fc00`; Android run #719 and supply-chain run #9 passed on that exact SHA. Do not claim release readiness while any external gate above remains open.
