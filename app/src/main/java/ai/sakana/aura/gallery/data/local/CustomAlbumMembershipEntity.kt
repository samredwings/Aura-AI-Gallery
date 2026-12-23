package ai.sakana.aura.gallery.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "custom_album_memberships",
    primaryKeys = ["albumId", "contentUri"],
    foreignKeys = [
        ForeignKey(
            entity = CustomAlbumEntity::class,
            parentColumns = ["id"],
            childColumns = ["albumId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["contentUri"])],
)
data class CustomAlbumMembershipEntity(
    val albumId: String,
    val contentUri: String,
    val addedAtEpochMillis: Long,
)
