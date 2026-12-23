package ai.sakana.aura.gallery.domain.repository

import ai.sakana.aura.gallery.domain.customalbum.CustomAlbum
import kotlinx.coroutines.flow.Flow

interface CustomAlbumRepository {
    fun observeAlbums(): Flow<List<CustomAlbum>>
    suspend fun createAlbum(name: String): String
    suspend fun renameAlbum(albumId: String, name: String)
    suspend fun replaceAlbumMedia(albumId: String, mediaUris: List<String>)
    suspend fun deleteAlbum(albumId: String)
}
