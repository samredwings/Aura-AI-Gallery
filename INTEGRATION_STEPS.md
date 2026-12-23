# Aura AURA-11 / AURA-12 integration bundle

Base source inspected: `29953a6c27807a91d6b4582ae890ca3d8de661e5`  
Application code baseline: `2519e61a77f90cac4f5a01c7e3f29ac965e5d798`

This bundle contains the new, isolated AURA-11/AURA-12 paths only. It does not replace `android.yml`, `release.yml`, README/ROADMAP/PROJECT_PLAN/LOCAL_AGENT, Android production source, Room or provider code.

## Required Gradle metadata file

The SHA-256 Gradle verification metadata from the inspected repository tree is stored as `gradle/verification-metadata.xml.gz` to keep the transfer small. Its archive digest and the uncompressed 423,255-byte XML digest are pinned in `tools/supply_chain/restore_gradle_verification_metadata.py`. Both Android and supply-chain workflows restore it and verify both digests before any strict Gradle task. For local strict builds, first run `python3 tools/supply_chain/restore_gradle_verification_metadata.py` from the repository root.

If the compressed archive is unavailable or its digest check fails, regenerate metadata from a clean Gradle user home so detached Android/KSP configurations and the CycloneDX init-script classpath are actually resolved. Review repository/artifact origins and run the repository regression test; it checks the checksums for the artifacts that previously failed on CI.

```bash
GRADLE_USER_HOME=/tmp/aura-gradle-home-clean ./gradlew --no-daemon --max-workers=2 \
  --write-verification-metadata sha256 --stacktrace \
  --init-script tools/supply_chain/cyclonedx.init.gradle.kts clean \
  :app:check :app:testDebugUnitTest :app:lint :app:verifyRoborazziDebug \
  :app:compileDebugAndroidTestKotlin :app:cyclonedxDirectBom cyclonedxBom

GRADLE_USER_HOME=/tmp/aura-gradle-home-clean ./gradlew --no-daemon --max-workers=2 \
  --write-verification-metadata sha256 --stacktrace \
  :app:assembleDebug :app:assembleRelease :app:bundleRelease

python3 tools/supply_chain/test_supply_chain_tools.py
GRADLE_USER_HOME=/tmp/aura-gradle-home-clean ./gradlew --no-daemon \
  --dependency-verification=strict --stacktrace \
  :app:check :app:testDebugUnitTest :app:lint :app:verifyRoborazziDebug \
  :app:compileDebugAndroidTestKotlin :app:cyclonedxDirectBom --init-script \
  tools/supply_chain/cyclonedx.init.gradle.kts cyclonedxBom
```

The metadata generator does not always emit parent POMs and init-script plugin descriptors from detached configurations. The regression test is therefore a required completeness check: it reads the canonical compressed archive directly (so it does not depend on an earlier workflow step restoring the XML) and verifies all 22 CI-observed artifact SHA-256 records, including Guava, Jackson, JUnit, AAPT2, and the kotlinx-coroutines BOMs (1.6.4 and 1.10.2). Do not remove those records or disable strict verification to work around a failure.

## Apply and verify

1. Confirm `main` is still based on the inspected source SHA or rebase/review this patch against the new current HEAD.
2. Extract this archive at the repository root, preserving paths.
3. Run `python3 tools/supply_chain/restore_gradle_verification_metadata.py` to restore the exact SHA-256-pinned `gradle/verification-metadata.xml` before strict Gradle tasks.
4. Run `git diff --check` and the local test commands recorded in `docs/AURA-11-12_INTEGRATION_STATUS.md`.
5. Open a review of the new files; only merge after the exact-SHA Android and supply-chain Actions runs plus external acceptance gates are reviewed.

## Still external / not completed

Physical-device PERF/MEM runs, API 33/34/36 interactive permission acceptance, live Hugging Face and Colab tests, ONNX network capture, accessibility, second-device backup/restore, and signed APK/AAB verification were not run here. The evidence template is intentionally incomplete until a real operator supplies measurements and raw artifacts. The existing 13 December emulator failure remains historical and is not replaced by a claim of physical-device success.

The resolved OSV scan after runtime dependency remediation found 84 package/version records (2 critical, 38 high, 40 medium, 4 low). Aura's release runtime now selects Guava 33.7.2-android and protobuf-javalite 4.27.5, fixing the package versions previously flagged for CVE-2026-102554 and CVE-2024-7254. Residual findings for older Guava JRE and protobuf full/Kotlin components remain visible in the aggregate SBOM's other configurations; they require separate reachability triage. These findings are not proof every affected component ships in or is reachable from the production APK. Review the full report and dependency paths before fixing or suppressing anything. The current candidate adds no vulnerability suppressions or license exceptions.
