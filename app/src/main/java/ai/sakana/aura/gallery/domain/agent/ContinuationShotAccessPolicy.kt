package ai.sakana.aura.gallery.domain.agent

/** Applies the caller's current media-permission snapshot to continuation suggestions and saves. */
object ContinuationShotAccessPolicy {
    fun filter(
        sequences: List<ShotSequence>,
        permittedUris: Set<String>,
    ): List<ShotSequence> = sequences.mapNotNull { sequence ->
        val permitted = sequence.contentUris.filter(permittedUris::contains).distinct()
        sequence.copy(contentUris = permitted).takeIf { permitted.size >= MINIMUM_SEQUENCE_SIZE }
    }

    fun requirePermitted(
        requestedUris: List<String>,
        permittedUris: Set<String>,
    ): List<String> {
        val distinct = requestedUris.distinct()
        require(distinct.size >= MINIMUM_SEQUENCE_SIZE) {
            "At least two accessible photos are needed for a continuation set."
        }
        require(distinct.all(permittedUris::contains)) {
            "Media access changed. Search for continuation shots again before saving."
        }
        return distinct
    }

    const val MINIMUM_SEQUENCE_SIZE = 2
}
