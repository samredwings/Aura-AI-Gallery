package ai.sakana.aura.gallery.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** Local metadata about how an image/video was generated or derived. */
@Entity(
    tableName = "generation_provenance",
    foreignKeys = [
        ForeignKey(
            entity = MediaItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaItemId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MediaItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentMediaItemId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["parentMediaItemId"]), Index(value = ["jobId"])],
)
data class GenerationProvenanceEntity(
    @androidx.room.PrimaryKey val mediaItemId: Long,
    val originKind: String = "UNKNOWN",
    val providerId: String? = null,
    val modelId: String? = null,
    val modelVersion: String? = null,
    val jobId: String? = null,
    val parentMediaItemId: Long? = null,
    val prompt: String? = null,
    val promptHash: String? = null,
    val seed: String? = null,
    val metadataTrust: String = "UNVERIFIED",
    val extractedAtEpochMillis: Long,
)

/** Typed, reviewable edges. Similarity evidence is never treated as identity proof. */
@Entity(
    tableName = "media_relationships",
    foreignKeys = [
        ForeignKey(entity = MediaItemEntity::class, parentColumns = ["id"], childColumns = ["fromMediaItemId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = MediaItemEntity::class, parentColumns = ["id"], childColumns = ["toMediaItemId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [
        Index(value = ["fromMediaItemId", "toMediaItemId", "relationshipType"], unique = true),
        Index(value = ["toMediaItemId"]),
        Index(value = ["relationshipType", "reviewState"]),
    ],
)
data class MediaRelationshipEntity(
    val fromMediaItemId: Long,
    val toMediaItemId: Long,
    val relationshipType: String,
    val evidenceSource: String,
    val confidenceScore: Float? = null,
    val algorithmVersion: String? = null,
    val reviewState: String = "SUGGESTED",
    val createdAtEpochMillis: Long,
    val reviewedAtEpochMillis: Long? = null,
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
)

/** User-named fictional visual-character profile; deliberately separate from person_clusters. */
@Entity(
    tableName = "generation_characters",
    foreignKeys = [
        ForeignKey(entity = MediaItemEntity::class, parentColumns = ["id"], childColumns = ["coverMediaItemId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index(value = ["coverMediaItemId"])],
)
data class GenerationCharacterEntity(
    @androidx.room.PrimaryKey val id: String,
    val name: String,
    val coverMediaItemId: Long? = null,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
)

@Entity(
    tableName = "generation_character_members",
    primaryKeys = ["characterId", "mediaItemId"],
    foreignKeys = [
        ForeignKey(entity = GenerationCharacterEntity::class, parentColumns = ["id"], childColumns = ["characterId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = MediaItemEntity::class, parentColumns = ["id"], childColumns = ["mediaItemId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["mediaItemId"])],
)
data class GenerationCharacterMemberEntity(
    val characterId: String,
    val mediaItemId: Long,
    val membershipSource: String = "USER_CONFIRMED",
    val addedAtEpochMillis: Long,
)

/** Versioned visual descriptors for generated assets/keyframes; never stores face-identity vectors. */
@Entity(
    tableName = "generation_visual_features",
    primaryKeys = ["mediaItemId", "featureModelId", "subjectIndex", "frameTimeMillis"],
    foreignKeys = [
        ForeignKey(entity = MediaItemEntity::class, parentColumns = ["id"], childColumns = ["mediaItemId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["featureModelId"]), Index(value = ["sourceFingerprint"])],
)
data class GenerationVisualFeatureEntity(
    val mediaItemId: Long,
    val featureModelId: String,
    val subjectIndex: Int,
    val frameTimeMillis: Long,
    val sourceFingerprint: String,
    val vectorBytes: ByteArray,
    val dimensions: Int,
    val analyzedAtEpochMillis: Long,
)

/** User-selected reference pointers; original files remain in the gallery and are never copied. */
@Entity(
    tableName = "generation_character_references",
    primaryKeys = ["characterId", "mediaItemId"],
    foreignKeys = [
        ForeignKey(
            entity = GenerationCharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MediaItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaItemId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["mediaItemId"])],
)
data class GenerationCharacterReferenceEntity(
    val characterId: String,
    val mediaItemId: Long,
    val referenceRole: String,
    val createdAtEpochMillis: Long,
)
