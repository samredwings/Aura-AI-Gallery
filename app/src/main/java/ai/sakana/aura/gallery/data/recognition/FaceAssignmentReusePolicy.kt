package ai.sakana.aura.gallery.data.recognition

/** User-confirmed person assignments are reusable only for the exact same source content. */
internal object FaceAssignmentReusePolicy {
    fun shouldReuse(previousSourceFingerprint: String?, currentSourceFingerprint: String): Boolean =
        previousSourceFingerprint != null && previousSourceFingerprint == currentSourceFingerprint
}
