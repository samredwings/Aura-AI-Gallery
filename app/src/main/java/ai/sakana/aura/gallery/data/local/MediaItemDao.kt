package ai.sakana.aura.gallery.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Upsert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaItemDao {
    @Query("SELECT * FROM media_items WHERE isAvailable = 1 AND isTrashed = 0 ORDER BY dateTakenEpochMillis DESC, id DESC")
    fun observeAvailable(): Flow<List<MediaItemEntity>>

    @Query("SELECT contentUri FROM media_items WHERE contentUri IN (:contentUris)")
    suspend fun getExistingContentUris(contentUris: List<String>): List<String>

    @Query("SELECT * FROM media_items WHERE isAvailable = 1 AND isTrashed = 0")
    suspend fun getAvailableNotTrashed(): List<MediaItemEntity>

    @Query("SELECT COUNT(*) FROM media_items WHERE isAvailable = 1 AND isTrashed = 0")
    suspend fun countAvailableNotTrashed(): Int

    @Query("SELECT contentUri, sha256Hash FROM media_items WHERE sha256Hash IS NOT NULL AND isAvailable = 1 AND isTrashed = 0")
    suspend fun getKnownSha256Hashes(): List<MediaItemSha256Row>

    @Query("SELECT contentUri, perceptualHash FROM media_items WHERE perceptualHash IS NOT NULL AND isAvailable = 1 AND isTrashed = 0")
    suspend fun getKnownPerceptualHashes(): List<MediaItemPerceptualHashRow>

    @Query("UPDATE media_items SET sha256Hash = :hash WHERE contentUri = :contentUri")
    suspend fun updateSha256Hash(contentUri: String, hash: String): Int

    @Query("UPDATE media_items SET perceptualHash = :hash WHERE contentUri = :contentUri")
    suspend fun updatePerceptualHash(contentUri: String, hash: Long): Int

    @Query("SELECT * FROM media_items WHERE isAvailable = 1 AND isTrashed = 1 ORDER BY trashedAtEpochMillis DESC, id DESC")
    fun observeTrashed(): Flow<List<MediaItemEntity>>

    @Query("SELECT id, contentUri, isFavorite, isTrashed, trashedAtEpochMillis, sizeBytes, dateModifiedEpochMillis, sha256Hash, perceptualHash FROM media_items")
    suspend fun getRefreshStateSnapshot(): List<MediaItemRefreshState>

    @Query("SELECT * FROM media_items WHERE sourceType = 'MEDIA_STORE'")
    suspend fun getMediaStoreRowsSnapshot(): List<MediaItemEntity>

    @Upsert
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPicked(items: List<MediaItemEntity>)

    @Query("UPDATE media_items SET isAvailable = 0 WHERE sourceType = 'MEDIA_STORE' AND mediaType = :mediaType AND isAvailable = 1")
    suspend fun markMediaStoreUnavailable(mediaType: String)

    @Query("UPDATE media_items SET isAvailable = 0 WHERE sourceType = 'MEDIA_STORE' AND contentUri IN (:contentUris) AND isAvailable = 1")
    suspend fun markMediaStoreItemsUnavailable(contentUris: List<String>)

    @Query("UPDATE media_items SET isFavorite = CASE WHEN isFavorite = 1 THEN 0 ELSE 1 END WHERE contentUri = :contentUri")
    suspend fun toggleFavorite(contentUri: String)

    @Query("UPDATE media_items SET isTrashed = 1, isAuraTrashed = 1, trashedAtEpochMillis = :trashedAt WHERE contentUri = :contentUri")
    suspend fun moveToAuraTrash(contentUri: String, trashedAt: Long)

    @Query("UPDATE media_items SET isTrashed = 1, isSystemTrashed = 1, trashedAtEpochMillis = :trashedAt WHERE contentUri = :contentUri")
    suspend fun moveToSystemTrash(contentUri: String, trashedAt: Long)

    @Query("UPDATE media_items SET isTrashed = 0, isAuraTrashed = 0, isSystemTrashed = 0, trashedAtEpochMillis = 0 WHERE contentUri = :contentUri")
    suspend fun restoreFromTrash(contentUri: String)
}
