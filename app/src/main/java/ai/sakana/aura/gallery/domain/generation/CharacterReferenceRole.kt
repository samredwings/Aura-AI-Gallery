package ai.sakana.aura.gallery.domain.generation

/** Roles are user-curated hints for future descriptors, never an inferred identity result. */
object CharacterReferenceRole {
    const val PRIMARY = "PRIMARY"
    const val SUPPORTING = "SUPPORTING"

    fun isValid(value: String): Boolean = value == PRIMARY || value == SUPPORTING
}
