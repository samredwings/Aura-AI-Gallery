package ai.sakana.aura.gallery.data.backup

import android.content.Context
import android.net.Uri
import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteStatement
import ai.sakana.aura.gallery.data.local.AuraGalleryDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Manual, password-encrypted backup of all app-owned Room table rows (not the original media files). */
@Singleton
internal class EncryptedRoomBackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val room: AuraGalleryDatabase,
) {
    private val operationMutex = Mutex()

    suspend fun exportTo(destination: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        operationMutex.withLock {
            val output = context.contentResolver.openOutputStream(destination, "w")
                ?: throw IOException("The selected backup destination could not be opened.")
            output.use { target ->
                EncryptedBackupCipher.encrypt(target, password) { encrypted -> writeDatabaseDump(encrypted) }
            }
        }
    }

    suspend fun restoreFrom(source: Uri, password: CharArray) = withContext(Dispatchers.IO) {
        operationMutex.withLock {
            val input = context.contentResolver.openInputStream(source)
                ?: throw IOException("The selected backup file could not be opened.")
            input.use { encrypted ->
                EncryptedBackupCipher.openDecryptedInputStream(encrypted, password).use { decrypted ->
                    GZIPInputStream(BufferedInputStream(decrypted)).use { gzip ->
                        DataInputStream(gzip).use { data ->
                            restoreDatabaseDump(data) {
                                // Finish AES-GCM authentication before marking the Room transaction
                                // successful. No decrypted backup bytes are written to disk.
                                val discard = ByteArray(64 * 1024)
                                while (decrypted.read(discard) >= 0) Unit
                                discard.fill(0)
                            }
                        }
                    }
                }
            }
            room.invalidationTracker.refreshVersionsAsync()
        }
    }

    private fun writeDatabaseDump(destination: OutputStream) {
        val database = room.openHelper.writableDatabase
        database.beginTransactionNonExclusive()
        try {
            val tables = userTables(database) - BackupCompatibility.LOCAL_ONLY_TABLES
            val descriptors = tables.map { table -> TableDescriptor(table, columns(database, table)) }
            val gzip = GZIPOutputStream(NonClosingOutputStream(destination))
            DataOutputStream(BufferedOutputStream(gzip)).use { output ->
                output.write(DUMP_MAGIC)
                output.writeInt(readPragmaInt(database, "user_version"))
                output.writeString(readRoomIdentityHash(database))
                output.writeInt(descriptors.size)
                descriptors.forEach { descriptor ->
                    output.writeString(descriptor.name)
                    output.writeInt(descriptor.columns.size)
                    descriptor.columns.forEach(output::writeString)
                }
                descriptors.forEach { descriptor ->
                    val table = quoteIdentifier(descriptor.name)
                    val rowCount = database.query("SELECT COUNT(*) FROM $table").use { cursor ->
                        check(cursor.moveToFirst()) { "Could not count rows in ${descriptor.name}." }
                        cursor.getLong(0)
                    }
                    output.writeLong(rowCount)
                    database.query("SELECT * FROM $table").use { cursor ->
                        while (cursor.moveToNext()) writeRow(output, cursor)
                    }
                }
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    private fun restoreDatabaseDump(input: DataInputStream, verifyAuthenticatedStream: () -> Unit) {
        val database = room.openHelper.writableDatabase
        val magic = ByteArray(DUMP_MAGIC.size)
        input.readFully(magic)
        require(magic.contentEquals(DUMP_MAGIC)) { "The encrypted file does not contain a supported Aura database backup." }
        val backupVersion = input.readInt()
        val liveVersion = readPragmaInt(database, "user_version")
        val backupIdentity = input.readString()
        val liveDescriptors = userTables(database).associateWith { columns(database, it) }
        val expectedTables = BackupCompatibility.expectedTables(
            backupVersion, backupIdentity, liveVersion, readRoomIdentityHash(database), liveDescriptors.keys,
        )
        val descriptorCount = input.readInt()
        require(descriptorCount in 1..MAX_TABLES) { "The backup table list is invalid." }
        val backupDescriptors = buildList {
            repeat(descriptorCount) {
                val table = input.readString()
                require(table in liveDescriptors) { "The backup contains an unknown table." }
                val columnCount = input.readInt()
                require(columnCount in 1..MAX_COLUMNS) { "The backup contains an invalid table definition." }
                val tableColumns = List(columnCount) { input.readString() }
                require(BackupCompatibility.columnsMatch(tableColumns, liveDescriptors.getValue(table))) { "The backup schema does not match table $table." }
                add(TableDescriptor(table, tableColumns))
            }
        }
        require(
            backupDescriptors.size == expectedTables.size &&
                backupDescriptors.map { it.name }.toSet() == expectedTables,
        ) {
            "The backup table list does not match its database version."
        }

        database.beginTransaction()
        try {
            database.execSQL("PRAGMA defer_foreign_keys = ON")
            (liveDescriptors.keys - BackupCompatibility.LOCAL_ONLY_TABLES).forEach { table -> database.execSQL("DELETE FROM ${quoteIdentifier(table)}") }
            backupDescriptors.forEach { descriptor ->
                val table = quoteIdentifier(descriptor.name)
                val columnsSql = descriptor.columns.joinToString(",") { quoteIdentifier(it) }
                val placeholders = List(descriptor.columns.size) { "?" }.joinToString(",")
                val statement = database.compileStatement("INSERT INTO $table ($columnsSql) VALUES ($placeholders)")
                statement.use { insertRows(input, it, descriptor.columns.size) }
            }
            database.query("PRAGMA foreign_key_check").use { violations ->
                if (violations.moveToFirst()) {
                    throw IllegalArgumentException("The backup contains inconsistent references between saved records.")
                }
            }
            require(input.read() == -1) { "The backup contains unexpected trailing data." }
            verifyAuthenticatedStream()
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    private fun insertRows(input: DataInputStream, statement: SupportSQLiteStatement, columnCount: Int) {
        val rowCount = input.readLong()
        require(rowCount in 0..MAX_ROWS_PER_TABLE) { "The backup contains an invalid row count." }
        repeat(rowCount.toInt()) {
            statement.clearBindings()
            repeat(columnCount) { index ->
                val bindIndex = index + 1
                when (input.readUnsignedByte()) {
                    VALUE_NULL -> statement.bindNull(bindIndex)
                    VALUE_INTEGER -> statement.bindLong(bindIndex, input.readLong())
                    VALUE_FLOAT -> statement.bindDouble(bindIndex, input.readDouble())
                    VALUE_STRING -> statement.bindString(bindIndex, input.readString())
                    VALUE_BLOB -> statement.bindBlob(bindIndex, input.readBytes())
                    else -> throw IllegalArgumentException("The backup contains an unknown value type.")
                }
            }
            statement.execute()
        }
    }

    private fun writeRow(output: DataOutputStream, cursor: Cursor) {
        repeat(cursor.columnCount) { index ->
            when (cursor.getType(index)) {
                Cursor.FIELD_TYPE_NULL -> output.writeByte(VALUE_NULL)
                Cursor.FIELD_TYPE_INTEGER -> {
                    output.writeByte(VALUE_INTEGER)
                    output.writeLong(cursor.getLong(index))
                }
                Cursor.FIELD_TYPE_FLOAT -> {
                    output.writeByte(VALUE_FLOAT)
                    output.writeDouble(cursor.getDouble(index))
                }
                Cursor.FIELD_TYPE_STRING -> {
                    output.writeByte(VALUE_STRING)
                    output.writeString(cursor.getString(index))
                }
                Cursor.FIELD_TYPE_BLOB -> {
                    output.writeByte(VALUE_BLOB)
                    output.writeBytes(cursor.getBlob(index))
                }
                else -> throw IllegalArgumentException("Unsupported SQLite value type in column ${cursor.getColumnName(index)}.")
            }
        }
    }

    private fun userTables(database: SupportSQLiteDatabase): List<String> =
        database.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' " +
                "AND name NOT LIKE 'sqlite_%' " +
                "AND name NOT IN ('android_metadata', 'room_master_table') ORDER BY name",
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }

    private fun columns(database: SupportSQLiteDatabase, table: String): List<String> =
        database.query("SELECT * FROM ${quoteIdentifier(table)} LIMIT 0").use { cursor ->
            List(cursor.columnCount) { cursor.getColumnName(it) }
        }

    private fun readPragmaInt(database: SupportSQLiteDatabase, pragma: String): Int =
        database.query("PRAGMA $pragma").use { cursor ->
            check(cursor.moveToFirst()) { "Could not read SQLite $pragma." }
            cursor.getInt(0)
        }

    private fun readRoomIdentityHash(database: SupportSQLiteDatabase): String =
        database.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { cursor ->
            check(cursor.moveToFirst()) { "The Room schema identity is missing." }
            cursor.getString(0)
        }

    private fun quoteIdentifier(value: String): String = "`" + value.replace("`", "``") + "`"

    private data class TableDescriptor(val name: String, val columns: List<String>)

    private companion object {
        val DUMP_MAGIC = "AURADMP1".toByteArray(Charsets.US_ASCII)
        const val VALUE_NULL = 0
        const val VALUE_INTEGER = 1
        const val VALUE_FLOAT = 2
        const val VALUE_STRING = 3
        const val VALUE_BLOB = 4
        const val MAX_TABLES = 128
        const val MAX_COLUMNS = 256
        const val MAX_ROWS_PER_TABLE = 20_000_000L
        const val MAX_FIELD_BYTES = 256 * 1024 * 1024
    }
}

private fun DataOutputStream.writeString(value: String) {
    val bytes = value.toByteArray(Charsets.UTF_8)
    writeBytes(bytes)
}

private fun DataOutputStream.writeBytes(value: ByteArray) {
    writeInt(value.size)
    write(value)
}

private fun DataInputStream.readString(): String = String(readBytes(), Charsets.UTF_8)

private fun DataInputStream.readBytes(): ByteArray {
    val size = readInt()
    require(size in 0..256 * 1024 * 1024) { "The backup contains an invalid field length." }
    return ByteArray(size).also(::readFully)
}

private class NonClosingOutputStream(private val delegate: OutputStream) : OutputStream() {
    override fun write(value: Int) = delegate.write(value)
    override fun write(buffer: ByteArray, offset: Int, length: Int) = delegate.write(buffer, offset, length)
    override fun flush() = delegate.flush()
    override fun close() = flush()
}
