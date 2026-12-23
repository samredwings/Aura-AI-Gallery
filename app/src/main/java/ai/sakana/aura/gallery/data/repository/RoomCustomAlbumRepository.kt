package ai.sakana.aura.gallery.data.repository

import androidx.room.withTransaction
import ai.sakana.aura.gallery.data.local.AuraGalleryDatabase
import ai.sakana.aura.gallery.data.local.CustomAlbumEntity
import ai.sakana.aura.gallery.data.local.CustomAlbumMembershipEntity
import ai.sakana.aura.gallery.domain.customalbum.CustomAlbum
import ai.sakana.aura.gallery.domain.customalbum.CustomAlbumRules
import ai.sakana.aura.gallery.domain.repository.CustomAlbumRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class RoomCustomAlbumRepository @Inject constructor(
    private val database: AuraGalleryDatabase,
) : CustomAlbumRepository {
    private val dao get() = database.customAlbumDao()

    override fun observeAlbums(): Flow<List<CustomAlbum>> = dao.observeAlbumsWithMemberships().map { rows ->
        rows.map { row ->
            CustomAlbum(
                id = row.album.id,
                name = row.album.name,
                mediaUris = row.memberships.sortedByDescending { it.addedAtEpochMillis }
                    .map(CustomAlbumMembershipEntity::contentUri),
                createdAtEpochMillis = row.album.createdAtEpochMillis,
                updatedAtEpochMillis = row.album.updatedAtEpochMillis,
            )
        }
    }

    override suspend fun createAlbum(name: String): String {
        val safeName = CustomAlbumRules.normalizeName(name)
        val now = System.currentTimeMillis()
        val albumId = UUID.randomUUID().toString()
        database.withTransaction {
            dao.insertAlbum(
                CustomAlbumEntity(
                    id = albumId,
                    name = safeName,
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now,
                ),
            )
        }
        return albumId
    }

    override suspend fun renameAlbum(albumId: String, name: String) {
        require(albumId.isNotBlank()) { "Choose a custom album first." }
        val safeName = CustomAlbumRules.normalizeName(name)
        check(dao.renameAlbum(albumId, safeName, System.currentTimeMillis()) == 1) {
            "This custom album no longer exists."
        }
    }

    override suspend fun replaceAlbumMedia(albumId: String, mediaUris: List<String>) {
        require(albumId.isNotBlank()) { "Choose a custom album first." }
        val safeUris = CustomAlbumRules.normalizeMembership(mediaUris)
        val now = System.currentTimeMillis()
        database.withTransaction {
            check(dao.countAlbum(albumId) == 1) { "This custom album no longer exists." }
            dao.deleteAllMemberships(albumId)
            if (safeUris.isNotEmpty()) {
                dao.insertMemberships(
                    safeUris.map { uri ->
                        CustomAlbumMembershipEntity(
                            albumId = albumId,
                            contentUri = uri,
                            addedAtEpochMillis = now,
                        )
                    },
                )
            }
            check(dao.touchAlbum(albumId, now) == 1) { "This custom album no longer exists." }
        }
    }

    override suspend fun deleteAlbum(albumId: String) {
        require(albumId.isNotBlank()) { "Choose a custom album first." }
        check(dao.deleteAlbum(albumId) == 1) { "This custom album no longer exists." }
    }
}
