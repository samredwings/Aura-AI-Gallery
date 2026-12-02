# Account 3 — Historical Change Log (Dedup, Edit History, Cloud)

> **Historical archive/change log — superseded.** The android/rebuild-m1 base, Room v7 assumptions, “not compiled” state and file inventory below describe the original Account 3 handoff snapshot only. That branch is not a live remote ref; GitHub's live branch inventory was checked on 1 December 2026 and main is the current source of truth.
>
> **Current disposition (1 December 2026):** duplicate detection/review and non-destructive tone editing/export are integrated on main, with Room schema v11 and migrations from the authentic v7 baseline. Exact SHA-256 duplicates, perceptual-hash similarity candidates, review actions and recoverable Trash are in the active application. The older Account 3 cloud-provider implementation inventory is not part of the current source tree; cloud backup remains parked and its feature flags are disabled. Do not use this historical task list as a current to-do list. See ../../README.md, ../../ROADMAP.md and ../PROJECT_PLAN.md.

Base: `android/rebuild-m1` snapshot (Room v7, package `ai.sakana.aura.gallery`). Paths below are under
`app/src/main/java/ai/sakana/aura/gallery/` unless marked TEST. Rule: every file Account 3 creates or modifies is listed here.

## Status: all 10 tasks written. NOT compiled or run (no Gradle in my sandbox). See DEPENDENCIES_FOR_ACCOUNT_1.md.

## Files MODIFIED (the only edits to existing files)
| File | Change | Compatibility |
|---|---|---|
| `data/export/MediaEditorExporter.kt` | Rewritten: atomic IS_PENDING write via AtomicMediaWriter, EXIF copy, quality/location options, progress + completion callbacks. | Original `saveToneEdit(context, item, matrixValues)` signature kept and behaves as before. |

No other file owned by Account 1 or 2 was edited. GalleryScreen.kt, the database, DAO, build files, manifest and DI modules are untouched.

## Files CREATED
**Task 1/2 dedup** (`data/deduplication/`): Sha256Hasher, MediaByteSource, DuplicateKeepPolicy, ExactDuplicateDetector,
HammingDistance, PerceptualHashGenerator (DHash + Android source), SimilarPhotoGrouper (+ DisjointSet), SimilarPhotoDetector.
`domain/usecase/`: DetectExactDuplicatesUseCase, DetectSimilarPhotosUseCase. `ui/dedup/DuplicateReviewScreen.kt` (two tabs).
**Task 3 edit history**: `data/local/EditHistoryEntity.kt`, `data/local/EditHistoryDao.kt` (NOT yet registered in the DB),
`domain/editing/EditHistoryRules.kt`, `ui/edit/EditHistoryPanel.kt`.
**Task 4 export**: `data/export/` AtomicMediaWriter, ExifTagPolicy, EditMetadataJson, ExportSettings, `ui/edit/ExportProgressSheet.kt`,
`ui/settings/ExportSettingsSection.kt`.
**Tasks 5-10 cloud** (`data/cloud/`): CloudModels, MiniJson, BackupManifestJson, CloudApi (+LocalMediaGateway), RetryPolicy,
CloudConflictResolver, CloudSyncEngine, CloudRepository (+state stores, EngineBackedCloudRepository), GoogleDriveBackupManager,
MegaBackupManager, TeraboxBackupManager (+token manager), CloudProviderFactory (+CloudSettings), BackupPolicy, DriveRestApi,
MediaStoreLocalGateway. `domain/usecase/CloudUseCases.kt` (Sync, Import, ResolveConflict). `ui/settings/CloudSettingsSection.kt`,
`ui/cloud/ConflictResolutionSheet.kt`.
**TEST** (`app/src/test/.../`): ExactDuplicateDetectorTest, PerceptualHashGeneratorTest, SimilarPhotoGrouperTest, EditHistoryRulesTest,
MediaEditorExporterTest, CloudSyncEngineTest, CloudManagersTest, CloudTestSupport (fakes).
**Outside src**: `account3-pending/BackupWorker.kt`, `DedupWorker.kt` (need WorkManager + hilt-work), `docs/account3/*`.

## Deviations from the assignment sheet
- AuraEditorScreen / SettingsScreen are private inside GalleryScreen.kt, so their Task 3/4/8 UI ships as standalone composables.
- No MEGA or TeraBox SDK adapter (SDK/API access missing); their managers, tests and factory handling are complete.
- Google Drive adapter is plain REST (`DriveRestApi`), no Google client library; only the sign-in token provider is missing.
- Details and the semantic choices needing your decision: DEPENDENCIES_FOR_ACCOUNT_1.md section F.
