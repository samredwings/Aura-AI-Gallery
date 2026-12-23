package ai.sakana.aura.gallery.data.backup

/**
 * Which backups can restore into the current schema. From v18 on, every newer version only added
 * whole tables, so older rows insert unchanged and the newer tables are left empty.
 * A future migration that alters a column must add an explicit transformation here.
 */
internal object BackupCompatibility {
    const val CURRENT_VERSION = 21

    /** Device-local state: never exported, never cleared by a restore. */
    val LOCAL_ONLY_TABLES = setOf("operation_jobs")

    private val identityByVersion = mapOf(
        18 to "2f5ae5ee6c9f92fafcb9942f4a60f390",
        19 to "a8d5c52325c5720c8a96efbb307bed7c",
        20 to "46abbbc80523ce83687ff72a9c822bca",
    )

    private val tablesAddedIn = mapOf(
        19 to setOf("agent_edit_jobs"),
        20 to setOf("custom_albums", "custom_album_memberships"),
    )

    /** Returns the tables a backup of [backupVersion] must contain, or throws if unsupported. */
    fun expectedTables(
        backupVersion: Int,
        backupIdentity: String,
        liveVersion: Int,
        liveIdentity: String,
        liveTables: Set<String>,
    ): Set<String> {
        check(liveVersion == CURRENT_VERSION) { "Backup compatibility was not updated for database version $liveVersion." }
        val identity = if (backupVersion == liveVersion) liveIdentity else identityByVersion[backupVersion]
        requireNotNull(identity) {
            "This backup uses database version $backupVersion, which this app cannot restore."
        }
        require(backupIdentity == identity) { "This backup was created with a different Aura database schema." }
        val newer = tablesAddedIn.filterKeys { it > backupVersion }.values.flatten().toSet()
        return liveTables - newer - LOCAL_ONLY_TABLES
    }

    /** Column order differs between migrated and freshly created databases, so compare by name. */
    fun columnsMatch(backup: List<String>, live: List<String>): Boolean =
        backup.size == live.size && backup.toSet().size == backup.size && backup.toSet() == live.toSet()
}
