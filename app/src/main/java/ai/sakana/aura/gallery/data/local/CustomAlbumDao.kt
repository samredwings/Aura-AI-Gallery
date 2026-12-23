package ai.sakana.aura.gallery.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomAlbumDao {
    @Transaction
    @Query("SELECT * FROM custom_albums ORDER BY updatedAtEpochMillis DESC, name COLLATE NOCASE ASC")
    fun observeAlbumsWithMemberships(): Flow<List<CustomAlbumWithMemberships>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAlbum(album: CustomAlbumEntity)

    @Query("SELECT COUNT(*) FROM custom_albums WHERE id = :albumId")
    suspend fun countAlbum(albumId: String): Int

    @Query("UPDATE custom_albums SET name = :name, updatedAtEpochMillis = :updatedAtEpochMillis WHERE id = :albumId")
    suspend fun renameAlbum(albumId: String, name: String, updatedAtEpochMillis: Long): Int

    @Query("UPDATE custom_albums SET updatedAtEpochMillis = :updatedAtEpochMillis WHERE id = :albumId")
    suspend fun touchAlbum(albumId: String, updatedAtEpochMillis: Long): Int

    @Query("DELETE FROM custom_album_memberships WHERE albumId = :albumId")
    suspend fun deleteAllMemberships(albumId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMemberships(memberships: List<CustomAlbumMembershipEntity>)

    @Query("DELETE FROM custom_albums WHERE id = :albumId")
    suspend fun deleteAlbum(albumId: String): Int
}
