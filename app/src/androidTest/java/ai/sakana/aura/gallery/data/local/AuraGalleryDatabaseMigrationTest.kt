package ai.sakana.aura.gallery.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuraGalleryDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AuraGalleryDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @After
    fun cleanUp() {
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(TEST_DATABASE)
    }

    @Test
    fun migration1To16_preservesMediaAcrossFullHistoricalChain() {
        helper.createDatabase(TEST_DATABASE, 1).apply {
            insertMedia("content://aura/migration-v1")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            16,
            true,
            AuraGalleryDatabase.MIGRATION_1_2,
            AuraGalleryDatabase.MIGRATION_2_3,
            AuraGalleryDatabase.MIGRATION_3_4,
            AuraGalleryDatabase.MIGRATION_4_5,
            AuraGalleryDatabase.MIGRATION_5_6,
            AuraGalleryDatabase.MIGRATION_6_7,
            AuraGalleryDatabase.MIGRATION_7_8,
            AuraGalleryDatabase.MIGRATION_8_9,
            AuraGalleryDatabase.MIGRATION_9_10,
            AuraGalleryDatabase.MIGRATION_10_11,
            AuraGalleryDatabase.MIGRATION_11_12,
            AuraGalleryDatabase.MIGRATION_12_13,
            AuraGalleryDatabase.MIGRATION_13_14,
            AuraGalleryDatabase.MIGRATION_14_15,
            AuraGalleryDatabase.MIGRATION_15_16,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v1")
            assertTableExists(migrated, "agent_messages")
            assertTableExists(migrated, "agent_pending_actions")
            assertTableExists(migrated, "agent_edit_jobs")
            assertTableExists(migrated, "agent_memories")
            listOf(
                "generation_provenance",
                "media_relationships",
                "generation_characters",
                "generation_character_members",
                "generation_visual_features",
                "generation_character_references",
            ).forEach { tableName -> assertTableExists(migrated, tableName) }
            listOf(
                "scene_embeddings",
                "detected_faces",
                "ai_sets",
                "ai_set_memberships",
                "face_embeddings",
                "person_clusters",
                "edit_history",
                "recognition_progress",
                "media_versions",
                "agent_skills",
            ).forEach { tableName -> assertTableExists(migrated, tableName) }
        } finally {
            migrated.close()
        }
    }


    @Test
    fun migration16To17_dropsUnwiredAgentEditJobsAndPreservesGalleryAndAgentMemory() {
        helper.createDatabase(TEST_DATABASE, 16).apply {
            insertMedia("content://aura/migration-v16-v17")
            execSQL("INSERT INTO agent_memories (id, content, createdAtEpochMillis, updatedAtEpochMillis) VALUES ('memory-v16', 'keep this memory', 10, 20)")
            execSQL("INSERT INTO agent_edit_jobs (id, requestMessageId, requestText, attachmentUrisJson, stage, planJson, previewContentUri, committedVersionContentUri, providerId, requiresCloudApproval, cloudApprovedAtEpochMillis, createdAtEpochMillis, updatedAtEpochMillis, errorMessage) VALUES ('unused-job', NULL, 'unused', '[]', 'REQUEST', NULL, NULL, NULL, NULL, 1, NULL, 10, 10, NULL)")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            17,
            true,
            AuraGalleryDatabase.MIGRATION_16_17,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v16-v17")
            assertTableMissing(migrated, "agent_edit_jobs")
            migrated.query("SELECT content FROM agent_memories WHERE id = 'memory-v16'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("keep this memory", cursor.getString(0))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration17To18_preservesLegacyAuraTrashAndSeparatesSystemTrashState() {
        val uri = "content://media/external/images/media/1718"
        helper.createDatabase(TEST_DATABASE, 17).apply {
            insertMedia(uri)
            execSQL("UPDATE media_items SET isTrashed = 1, trashedAtEpochMillis = 1700000000000 WHERE contentUri = '$uri'")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            18,
            true,
            AuraGalleryDatabase.MIGRATION_17_18,
        )
        try {
            migrated.query(
                "SELECT isTrashed, isAuraTrashed, isSystemTrashed, trashedAtEpochMillis FROM media_items WHERE contentUri = ?",
                arrayOf(uri),
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals(1, cursor.getInt(1))
                assertTrue("Legacy Aura trash must not be mistaken for Android system trash", cursor.isNull(2))
                assertEquals(1_700_000_000_000L, cursor.getLong(3))
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration11To12_addsGenerationIntelligenceWithoutChangingExistingMedia() {
        helper.createDatabase(TEST_DATABASE, 11).apply {
            insertMedia("content://aura/migration-v11-v12")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            12,
            true,
            AuraGalleryDatabase.MIGRATION_11_12,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v11-v12")
            listOf(
                "generation_provenance",
                "media_relationships",
                "generation_characters",
                "generation_character_members",
                "generation_visual_features",
            ).forEach { tableName -> assertTableExists(migrated, tableName) }
            val foreignKeys = migrated.query("PRAGMA foreign_key_list(generation_provenance)")
            try {
                assertTrue(foreignKeys.moveToFirst())
            } finally {
                foreignKeys.close()
            }
        } finally {
            migrated.close()
        }
    }


    @Test
    fun migration15To16_addsLocalAgentMemoryWithoutChangingExistingChatOrSkills() {
        helper.createDatabase(TEST_DATABASE, 15).apply {
            execSQL("INSERT INTO agent_messages (fromUser, text, createdAtEpochMillis, attachmentUrisJson) VALUES (1, 'keep this chat', 321, '[]')")
            execSQL("INSERT INTO agent_skills (id, name, description, instructions, sourceUri, enabled, createdAtEpochMillis) VALUES ('existing-skill', 'Existing', 'Saved skill', 'Reference only', NULL, 0, 123)")
            close()
        }
        val migrated = helper.runMigrationsAndValidate(TEST_DATABASE, 16, true, AuraGalleryDatabase.MIGRATION_15_16)
        try {
            assertTableExists(migrated, "agent_memories")
            migrated.query("SELECT fromUser, text, createdAtEpochMillis, attachmentUrisJson FROM agent_messages").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals("keep this chat", cursor.getString(1))
                assertEquals(321L, cursor.getLong(2))
                assertEquals("[]", cursor.getString(3))
            }
            migrated.query("SELECT id, enabled FROM agent_skills WHERE id = 'existing-skill'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("existing-skill", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
            }
        } finally { migrated.close() }
    }

    @Test
    fun migration14To15_addsAttachmentReferencesWithoutChangingExistingChat() {
        helper.createDatabase(TEST_DATABASE, 14).apply {
            execSQL("INSERT INTO agent_messages (fromUser, text, createdAtEpochMillis) VALUES (1, 'before migration', 123)")
            close()
        }
        val migrated = helper.runMigrationsAndValidate(TEST_DATABASE, 15, true, AuraGalleryDatabase.MIGRATION_14_15)
        try {
            assertTableExists(migrated, "agent_edit_jobs")
            migrated.query("SELECT fromUser, text, createdAtEpochMillis, attachmentUrisJson FROM agent_messages").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals("before migration", cursor.getString(1))
                assertEquals(123L, cursor.getLong(2))
                assertEquals("[]", cursor.getString(3))
            }
        } finally { migrated.close() }
    }
    @Test
    fun migration13To14_addsCharacterReferencesWithoutChangingExistingMemberships() {
        helper.createDatabase(TEST_DATABASE, 13).apply {
            insertMedia("content://aura/migration-v13-reference")
            execSQL("INSERT INTO generation_characters (id, name, coverMediaItemId, createdAtEpochMillis, updatedAtEpochMillis) VALUES ('character-v13', 'Nova', 1, 10, 10)")
            execSQL("INSERT INTO generation_character_members (characterId, mediaItemId, membershipSource, addedAtEpochMillis) VALUES ('character-v13', 1, 'USER_CONFIRMED', 11)")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            14,
            true,
            AuraGalleryDatabase.MIGRATION_13_14,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v13-reference")
            assertTableExists(migrated, "generation_character_references")
            migrated.query("SELECT characterId, mediaItemId FROM generation_character_members").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("character-v13", cursor.getString(0))
                assertEquals(1L, cursor.getLong(1))
            }
            migrated.query("PRAGMA foreign_key_list(generation_character_references)").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.count >= 2)
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration12To13_addsPendingAgentActionsAndPreservesChatHistory() {
        helper.createDatabase(TEST_DATABASE, 12).apply {
            insertMedia("content://aura/migration-v12-v13")
            execSQL("INSERT INTO agent_messages (fromUser, text, createdAtEpochMillis) VALUES (1, 'saved conversation', 42)")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            13,
            true,
            AuraGalleryDatabase.MIGRATION_12_13,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v12-v13")
            assertTableExists(migrated, "agent_pending_actions")
            val messages = migrated.query("SELECT text FROM agent_messages")
            try {
                assertTrue(messages.moveToFirst())
                assertEquals("saved conversation", messages.getString(0))
            } finally {
                messages.close()
            }
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration10To11_createsLocalAgentMessageHistory() {
        helper.createDatabase(TEST_DATABASE, 10).apply {
            insertMedia("content://aura/migration-v10-v11")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            11,
            true,
            AuraGalleryDatabase.MIGRATION_10_11,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v10-v11")
            assertTableExists(migrated, "agent_messages")
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration6To7_preservesMediaAndMatchesExportedV7Schema() {
        helper.createDatabase(TEST_DATABASE, 6).apply {
            insertMedia("content://aura/migration-v6-v7")
            close()
        }

        // MigrationTestHelper validates the resulting schema against the checked-in 7.json,
        // including columns, defaults, indexes, primary key, and foreign-key constraints.
        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            7,
            true,
            AuraGalleryDatabase.MIGRATION_6_7,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v6-v7")
            assertTableExists(migrated, "face_embeddings")
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration6To10_preservesMediaAndAppliesEveryRecordedMigration() {
        helper.createDatabase(TEST_DATABASE, 6).apply {
            insertMedia("content://aura/migration-v6")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            10,
            true,
            AuraGalleryDatabase.MIGRATION_6_7,
            AuraGalleryDatabase.MIGRATION_7_8,
            AuraGalleryDatabase.MIGRATION_8_9,
            AuraGalleryDatabase.MIGRATION_9_10,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v6")
            assertTableExists(migrated, "face_embeddings")
            assertTableExists(migrated, "person_clusters")
            assertTableExists(migrated, "edit_history")
            assertTableExists(migrated, "recognition_progress")
            assertTableExists(migrated, "media_versions")
            assertTableExists(migrated, "agent_skills")
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration7To8_preservesMediaAndValidatesHistoricalSchema() {
        helper.createDatabase(TEST_DATABASE, 7).apply {
            insertMedia("content://aura/migration-v7-v8")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            8,
            true,
            AuraGalleryDatabase.MIGRATION_7_8,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v7-v8")
            assertColumnExists(migrated, "media_items", "sha256Hash")
            assertColumnExists(migrated, "media_items", "perceptualHash")
            assertColumnExists(migrated, "detected_faces", "personClusterId")
            assertColumnExists(migrated, "scene_embeddings", "isVideoFrame")
            assertColumnExists(migrated, "scene_embeddings", "videoUri")
            assertTableExists(migrated, "person_clusters")
            assertTableExists(migrated, "edit_history")
        } finally {
            migrated.close()
        }
    }
    @Test
    fun migration8To10_preservesMediaAndCreatesNewTables() {
        helper.createDatabase(TEST_DATABASE, 8).apply {
            insertMedia("content://aura/migration-v8")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            10,
            true,
            AuraGalleryDatabase.MIGRATION_8_9,
            AuraGalleryDatabase.MIGRATION_9_10,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v8")
            assertTableExists(migrated, "recognition_progress")
            assertTableExists(migrated, "media_versions")
            assertTableExists(migrated, "agent_skills")
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration9To10_preservesMediaAndCreatesVersionAndSkillTables() {
        helper.createDatabase(TEST_DATABASE, 9).apply {
            insertMedia("content://aura/migration-v9")
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            10,
            true,
            AuraGalleryDatabase.MIGRATION_9_10,
        )
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v9")
            assertTableExists(migrated, "media_versions")
            assertTableExists(migrated, "agent_skills")
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration18To19_recreatesRoomBackedAgentEditJobsAndPreservesMedia() {
        helper.createDatabase(TEST_DATABASE, 18).apply {
            insertMedia("content://aura/migration-v18-v19")
            close()
        }
        val migrated = helper.runMigrationsAndValidate(TEST_DATABASE, 19, true, AuraGalleryDatabase.MIGRATION_18_19)
        try {
            assertMediaPreserved(migrated, "content://aura/migration-v18-v19")
            assertTableExists(migrated, "agent_edit_jobs")
            assertColumnExists(migrated, "agent_edit_jobs", "requestMessageId")
            assertColumnExists(migrated, "agent_edit_jobs", "attachmentUrisJson")
            assertColumnExists(migrated, "agent_edit_jobs", "previewContentUri")
            assertColumnExists(migrated, "agent_edit_jobs", "committedVersionContentUri")
            migrated.execSQL("""
                INSERT INTO agent_edit_jobs (id, requestMessageId, requestText, attachmentUrisJson, stage, planJson,
                    previewContentUri, committedVersionContentUri, providerId, requiresCloudApproval,
                    cloudApprovedAtEpochMillis, createdAtEpochMillis, updatedAtEpochMillis, errorMessage)
                VALUES ('job-1', 7, 'Edit this photo', '[]', 'PLANNED', '{"tool":"open_tone_editor"}', NULL, NULL, NULL, 0, NULL, 100, 100, NULL)
            """.trimIndent())
            migrated.query("SELECT stage, requestMessageId FROM agent_edit_jobs WHERE id = 'job-1'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("PLANNED", cursor.getString(0))
                assertEquals(7L, cursor.getLong(1))
            }
            assertIndexExists(migrated, "index_agent_edit_jobs_stage_updatedAtEpochMillis")
            assertIndexExists(migrated, "index_agent_edit_jobs_requestMessageId")
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migration19To20_addsCustomAlbumsWithoutChangingMediaAndCascadesMembershipsOnly() {
        val originalUri = "content://aura/migration-v19-v20"
        helper.createDatabase(TEST_DATABASE, 19).apply {
            insertMedia(originalUri)
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DATABASE,
            20,
            true,
            AuraGalleryDatabase.MIGRATION_19_20,
        )
        try {
            assertMediaPreserved(migrated, originalUri)
            assertTableExists(migrated, "custom_albums")
            assertTableExists(migrated, "custom_album_memberships")
            assertIndexExists(migrated, "index_custom_albums_updatedAtEpochMillis")
            assertIndexExists(migrated, "index_custom_album_memberships_contentUri")
            // MigrationTestHelper exposes a raw SQLite connection; enable FK checks explicitly
            // so this assertion verifies the declared ON DELETE CASCADE behavior.
            migrated.execSQL("PRAGMA foreign_keys = ON")
            migrated.execSQL(
                "INSERT INTO custom_albums (id, name, createdAtEpochMillis, updatedAtEpochMillis) VALUES ('custom-1', 'Trip', 10, 20)",
            )
            migrated.execSQL(
                "INSERT INTO custom_album_memberships (albumId, contentUri, addedAtEpochMillis) VALUES ('custom-1', ?, 30)",
                arrayOf(originalUri),
            )
            migrated.execSQL("DELETE FROM custom_albums WHERE id = 'custom-1'")
            migrated.query(
                "SELECT contentUri FROM custom_album_memberships WHERE albumId = 'custom-1'",
            ).use { cursor -> assertTrue("Album membership should cascade", !cursor.moveToFirst()) }
            assertMediaPreserved(migrated, originalUri)
        } finally {
            migrated.close()
        }
    }

    private fun assertIndexExists(database: SupportSQLiteDatabase, indexName: String) {
        database.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name = ?", arrayOf(indexName)).use { cursor ->
            assertTrue("Expected index $indexName after migration", cursor.moveToFirst())
        }
    }

    private fun SupportSQLiteDatabase.insertMedia(contentUri: String) {
        execSQL(
            """
            INSERT INTO media_items (
                volumeName, contentUri, sizeBytes, dateTakenEpochMillis,
                width, height, isFavorite, sourceType, isAvailable
            ) VALUES (
                'external_primary', '$contentUri', 1234, 1700000000000,
                640, 480, 1, 'MEDIA_STORE', 1
            )
            """.trimIndent(),
        )
    }

    private fun assertMediaPreserved(database: SupportSQLiteDatabase, contentUri: String) {
        database.query(
            "SELECT contentUri, sizeBytes, isFavorite FROM media_items WHERE contentUri = ?",
            arrayOf(contentUri),
        ).use { cursor ->
            assertTrue("Expected the original media row to survive migration", cursor.moveToFirst())
            assertEquals(contentUri, cursor.getString(0))
            assertEquals(1234L, cursor.getLong(1))
            assertEquals(1, cursor.getInt(2))
            assertTrue("Expected exactly one matching media row", !cursor.moveToNext())
        }
    }

    private fun assertColumnExists(database: SupportSQLiteDatabase, tableName: String, columnName: String) {
        database.query("PRAGMA table_info(`$tableName`)").use { cursor ->
            val nameColumn = cursor.getColumnIndexOrThrow("name")
            var found = false
            while (cursor.moveToNext()) {
                if (cursor.getString(nameColumn) == columnName) found = true
            }
            assertTrue("Expected column $columnName in $tableName after migration", found)
        }
    }
    @Test
    fun migration20To21_addsOperationJobsAndKeepsMedia() {
        helper.createDatabase(TEST_DATABASE, 20).apply {
            execSQL(
                "INSERT INTO custom_albums (id, name, createdAtEpochMillis, updatedAtEpochMillis) " +
                    "VALUES ('album-1', 'Kept', 1, 1)",
            )
            close()
        }
        val migrated = helper.runMigrationsAndValidate(TEST_DATABASE, 21, true, AuraGalleryDatabase.MIGRATION_20_21)
        try {
            assertTableExists(migrated, "operation_jobs")
            migrated.query("SELECT COUNT(*) FROM custom_albums").use { cursor ->
                assertTrue(cursor.moveToFirst() && cursor.getInt(0) == 1)
            }
        } finally {
            migrated.close()
        }
    }

    private fun assertTableMissing(database: SupportSQLiteDatabase, tableName: String) {
        database.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(tableName),
        ).use { cursor ->
            assertTrue("Expected table $tableName to be removed by migration", !cursor.moveToFirst())
        }
    }

    private fun assertTableExists(database: SupportSQLiteDatabase, tableName: String) {
        database.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(tableName),
        ).use { cursor ->
            assertTrue("Expected table $tableName after migration", cursor.moveToFirst())
        }
    }

    private companion object {
        const val TEST_DATABASE = "aura-gallery-room-migration-test"
    }
}
