package ai.sakana.aura.gallery.data.local

import androidx.room.Embedded
import androidx.room.Relation

data class CustomAlbumWithMemberships(
    @Embedded val album: CustomAlbumEntity,
    @Relation(parentColumn = "id", entityColumn = "albumId")
    val memberships: List<CustomAlbumMembershipEntity>,
)
