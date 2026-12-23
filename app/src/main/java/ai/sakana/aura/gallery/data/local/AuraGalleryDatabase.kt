package ai.sakana.aura.gallery.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MediaItemEntity::class, SceneEmbeddingEntity::class, DetectedFaceEntity::class, FaceEmbeddingEntity::class, AiSetEntity::class, AiSetMembershipEntity::class, PersonClusterEntity::class, EditHistoryEntity::class, RecognitionProgressEntity::class, MediaVersionEntity::class, AgentSkillEntity::class, AgentMessageEntity::class, GenerationProvenanceEntity::class, MediaRelationshipEntity::class, GenerationCharacterEntity::class, GenerationCharacterMemberEntity::class, GenerationVisualFeatureEntity::class, AgentPendingActionEntity::class, GenerationCharacterReferenceEntity::class, AgentMemoryEntity::class, AgentEditJobEntity::class, CustomAlbumEntity::class, CustomAlbumMembershipEntity::class, OperationJobEntity::class],
    version = 21,
    exportSchema = true,
)
abstract class AuraGalleryDatabase : RoomDatabase() {
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun operationJobDao(): OperationJobDao
    abstract fun mediaRecognitionDao(): MediaRecognitionDao
    abstract fun editHistoryDao(): EditHistoryDao
    abstract fun mediaVersionDao(): MediaVersionDao
    abstract fun agentSkillDao(): AgentSkillDao
    abstract fun agentMemoryDao(): AgentMemoryDao
    abstract fun agentMessageDao(): AgentMessageDao
    abstract fun agentPendingActionDao(): AgentPendingActionDao
    abstract fun agentEditJobDao(): AgentEditJobDao
    abstract fun customAlbumDao(): CustomAlbumDao
    abstract fun generationIntelligenceDao(): GenerationIntelligenceDao

    companion object {
        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `operation_jobs` (`id` TEXT NOT NULL, `operation` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, `startedAtEpochMillis` INTEGER, `finishedAtEpochMillis` INTEGER, `progress` INTEGER NOT NULL, `sourceContentUri` TEXT, `pendingOutputUri` TEXT, `publishedOutputUri` TEXT, `message` TEXT, `error` TEXT, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_operation_jobs_createdAtEpochMillis` ON `operation_jobs` (`createdAtEpochMillis`)")
            }
        }

        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `custom_albums` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_albums_updatedAtEpochMillis` ON `custom_albums` (`updatedAtEpochMillis`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `custom_album_memberships` (`albumId` TEXT NOT NULL, `contentUri` TEXT NOT NULL, `addedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`albumId`, `contentUri`), FOREIGN KEY(`albumId`) REFERENCES `custom_albums`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_album_memberships_contentUri` ON `custom_album_memberships` (`contentUri`)")
            }
        }

        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `agent_edit_jobs` (`id` TEXT NOT NULL, `requestMessageId` INTEGER, `requestText` TEXT NOT NULL, `attachmentUrisJson` TEXT NOT NULL, `stage` TEXT NOT NULL, `planJson` TEXT, `previewContentUri` TEXT, `committedVersionContentUri` TEXT, `providerId` TEXT, `requiresCloudApproval` INTEGER NOT NULL, `cloudApprovedAtEpochMillis` INTEGER, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, `errorMessage` TEXT, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_edit_jobs_stage_updatedAtEpochMillis` ON `agent_edit_jobs` (`stage`, `updatedAtEpochMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_edit_jobs_requestMessageId` ON `agent_edit_jobs` (`requestMessageId`)")
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN isAuraTrashed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_items ADD COLUMN isSystemTrashed INTEGER DEFAULT NULL")
                // Before v18 every trash row was an Aura-only soft delete.
                db.execSQL("UPDATE media_items SET isAuraTrashed = isTrashed")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // The edit-job stack was never connected to a user workflow; drop the unused table.
                // Existing photo edits and the active Agent conversation/memory tables are untouched.
                db.execSQL("DROP TABLE IF EXISTS agent_edit_jobs")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `agent_memories` (`id` TEXT NOT NULL, `content` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_memories_updatedAtEpochMillis` ON `agent_memories`(`updatedAtEpochMillis`)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE agent_messages ADD COLUMN attachmentUrisJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("CREATE TABLE IF NOT EXISTS `agent_edit_jobs` (`id` TEXT NOT NULL, `requestMessageId` INTEGER, `requestText` TEXT NOT NULL, `attachmentUrisJson` TEXT NOT NULL, `stage` TEXT NOT NULL, `planJson` TEXT, `previewContentUri` TEXT, `committedVersionContentUri` TEXT, `providerId` TEXT, `requiresCloudApproval` INTEGER NOT NULL, `cloudApprovedAtEpochMillis` INTEGER, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, `errorMessage` TEXT, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_edit_jobs_stage_updatedAtEpochMillis` ON `agent_edit_jobs`(`stage`, `updatedAtEpochMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_edit_jobs_requestMessageId` ON `agent_edit_jobs`(`requestMessageId`)")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS generation_character_references (characterId TEXT NOT NULL, mediaItemId INTEGER NOT NULL, referenceRole TEXT NOT NULL, createdAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(characterId, mediaItemId), FOREIGN KEY(characterId) REFERENCES generation_characters(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(mediaItemId) REFERENCES media_items(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generation_character_references_mediaItemId ON generation_character_references(mediaItemId)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS agent_pending_actions (id TEXT NOT NULL, sequence INTEGER NOT NULL, tool TEXT NOT NULL, argumentsJson TEXT NOT NULL, originalUserPrompt TEXT NOT NULL, createdAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(id))")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS generation_provenance (mediaItemId INTEGER NOT NULL, originKind TEXT NOT NULL, providerId TEXT, modelId TEXT, modelVersion TEXT, jobId TEXT, parentMediaItemId INTEGER, prompt TEXT, promptHash TEXT, seed TEXT, metadataTrust TEXT NOT NULL, extractedAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(mediaItemId), FOREIGN KEY(mediaItemId) REFERENCES media_items(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(parentMediaItemId) REFERENCES media_items(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generation_provenance_parentMediaItemId ON generation_provenance(parentMediaItemId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generation_provenance_jobId ON generation_provenance(jobId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS media_relationships (fromMediaItemId INTEGER NOT NULL, toMediaItemId INTEGER NOT NULL, relationshipType TEXT NOT NULL, evidenceSource TEXT NOT NULL, confidenceScore REAL, algorithmVersion TEXT, reviewState TEXT NOT NULL, createdAtEpochMillis INTEGER NOT NULL, reviewedAtEpochMillis INTEGER, id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, FOREIGN KEY(fromMediaItemId) REFERENCES media_items(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(toMediaItemId) REFERENCES media_items(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_media_relationships_fromMediaItemId_toMediaItemId_relationshipType ON media_relationships(fromMediaItemId, toMediaItemId, relationshipType)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_relationships_toMediaItemId ON media_relationships(toMediaItemId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_relationships_relationshipType_reviewState ON media_relationships(relationshipType, reviewState)")
                db.execSQL("CREATE TABLE IF NOT EXISTS generation_characters (id TEXT NOT NULL, name TEXT NOT NULL, coverMediaItemId INTEGER, createdAtEpochMillis INTEGER NOT NULL, updatedAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(coverMediaItemId) REFERENCES media_items(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generation_characters_coverMediaItemId ON generation_characters(coverMediaItemId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS generation_character_members (characterId TEXT NOT NULL, mediaItemId INTEGER NOT NULL, membershipSource TEXT NOT NULL, addedAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(characterId, mediaItemId), FOREIGN KEY(characterId) REFERENCES generation_characters(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(mediaItemId) REFERENCES media_items(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generation_character_members_mediaItemId ON generation_character_members(mediaItemId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS generation_visual_features (mediaItemId INTEGER NOT NULL, featureModelId TEXT NOT NULL, subjectIndex INTEGER NOT NULL, frameTimeMillis INTEGER NOT NULL, sourceFingerprint TEXT NOT NULL, vectorBytes BLOB NOT NULL, dimensions INTEGER NOT NULL, analyzedAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(mediaItemId, featureModelId, subjectIndex, frameTimeMillis), FOREIGN KEY(mediaItemId) REFERENCES media_items(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generation_visual_features_featureModelId ON generation_visual_features(featureModelId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_generation_visual_features_sourceFingerprint ON generation_visual_features(sourceFingerprint)")
            }
        }
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS agent_messages (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fromUser` INTEGER NOT NULL, `text` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS media_versions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sourceContentUri TEXT NOT NULL, versionContentUri TEXT NOT NULL, operation TEXT NOT NULL, prompt TEXT NOT NULL, modelId TEXT NOT NULL, createdAtEpochMillis INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_versions_sourceContentUri_createdAtEpochMillis ON media_versions(sourceContentUri, createdAtEpochMillis)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_media_versions_versionContentUri ON media_versions(versionContentUri)")
                db.execSQL("CREATE TABLE IF NOT EXISTS agent_skills (id TEXT NOT NULL, name TEXT NOT NULL, description TEXT NOT NULL, instructions TEXT NOT NULL, sourceUri TEXT, enabled INTEGER NOT NULL, createdAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(id))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_agent_skills_enabled_name ON agent_skills(enabled, name)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS recognition_progress (id INTEGER NOT NULL, currentItemIndex INTEGER NOT NULL, totalItems INTEGER NOT NULL, processedCount INTEGER NOT NULL, lastRunEpochMillis INTEGER NOT NULL, isPaused INTEGER NOT NULL, PRIMARY KEY(id))",
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN sha256Hash TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE media_items ADD COLUMN perceptualHash INTEGER DEFAULT NULL")
                db.execSQL("CREATE INDEX index_media_items_sha256Hash ON media_items(sha256Hash)")
                db.execSQL("CREATE INDEX index_media_items_perceptualHash ON media_items(perceptualHash)")
                db.execSQL("ALTER TABLE detected_faces ADD COLUMN personClusterId INTEGER DEFAULT NULL")
                db.execSQL("CREATE INDEX index_detected_faces_personClusterId ON detected_faces(personClusterId)")
                db.execSQL("ALTER TABLE scene_embeddings ADD COLUMN isVideoFrame INTEGER DEFAULT 0 NOT NULL")
                db.execSQL("ALTER TABLE scene_embeddings ADD COLUMN videoUri TEXT DEFAULT NULL")
                db.execSQL("CREATE INDEX index_scene_embeddings_videoUri ON scene_embeddings(videoUri)")
                db.execSQL("CREATE TABLE person_clusters (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, representativeFaceId INTEGER NOT NULL, confidence REAL NOT NULL, memberCount INTEGER NOT NULL DEFAULT 1, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX index_person_clusters_representative ON person_clusters(representativeFaceId)")
                db.execSQL("CREATE TABLE edit_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, contentUri TEXT NOT NULL, name TEXT NOT NULL, brightness REAL NOT NULL DEFAULT 0, contrast REAL NOT NULL DEFAULT 0, saturation REAL NOT NULL DEFAULT 0, warmth REAL NOT NULL DEFAULT 0, appliedAt INTEGER NOT NULL, isActive INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(contentUri) REFERENCES media_items(contentUri) ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX index_edit_history_contentUri ON edit_history(contentUri)")
            }
        }
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN mediaType TEXT NOT NULL DEFAULT 'IMAGE'")
                db.execSQL("ALTER TABLE media_items ADD COLUMN bucketName TEXT NOT NULL DEFAULT 'Other'")
                db.execSQL("ALTER TABLE media_items ADD COLUMN relativePath TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN durationMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_items ADD COLUMN isTrashed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_items ADD COLUMN trashedAtEpochMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_items_mediaType ON media_items(mediaType)")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS scene_embeddings (`contentUri` TEXT NOT NULL, `modelVersion` TEXT NOT NULL, `sourceFingerprint` TEXT NOT NULL, `vectorBytes` BLOB NOT NULL, `dimensions` INTEGER NOT NULL, `analyzedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`contentUri`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_scene_embeddings_modelVersion ON scene_embeddings(modelVersion)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_scene_embeddings_sourceFingerprint ON scene_embeddings(sourceFingerprint)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS detected_faces (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `contentUri` TEXT NOT NULL, `frameTimeMillis` INTEGER NOT NULL, `faceIndex` INTEGER NOT NULL, `leftNormalized` REAL NOT NULL, `topNormalized` REAL NOT NULL, `rightNormalized` REAL NOT NULL, `bottomNormalized` REAL NOT NULL, `yawDegrees` REAL NOT NULL, `rollDegrees` REAL NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_detected_faces_contentUri ON detected_faces(contentUri)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_detected_faces_contentUri_frameTimeMillis ON detected_faces(contentUri, frameTimeMillis)")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN dateModifiedEpochMillis INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS face_embeddings (`detectedFaceId` INTEGER NOT NULL, `modelVersion` TEXT NOT NULL, `vectorBytes` BLOB NOT NULL, `dimensions` INTEGER NOT NULL, PRIMARY KEY(`detectedFaceId`), FOREIGN KEY(`detectedFaceId`) REFERENCES `detected_faces`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_face_embeddings_modelVersion ON face_embeddings(modelVersion)")
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_items_sourceType_mediaType ON media_items(sourceType, mediaType)")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS ai_sets (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_ai_sets_updatedAtEpochMillis ON ai_sets(updatedAtEpochMillis)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS ai_set_memberships (`setId` TEXT NOT NULL, `contentUri` TEXT NOT NULL, `addedAtEpochMillis` INTEGER NOT NULL, PRIMARY KEY(`setId`, `contentUri`), FOREIGN KEY(`setId`) REFERENCES `ai_sets`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_ai_set_memberships_contentUri ON ai_set_memberships(contentUri)")
            }
        }
    }
}
