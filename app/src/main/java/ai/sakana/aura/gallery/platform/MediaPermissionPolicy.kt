package ai.sakana.aura.gallery.platform

/** Describes the actual visibility Android granted for image and video collections. */
enum class MediaAccessLevel { FULL, PARTIAL, DENIED }

/** Pure policy for Android's versioned shared-media permission model. */
object MediaPermissionPolicy {
    const val READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
    const val WRITE_EXTERNAL_STORAGE = "android.permission.WRITE_EXTERNAL_STORAGE"
    const val READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
    const val READ_MEDIA_VIDEO = "android.permission.READ_MEDIA_VIDEO"
    const val READ_MEDIA_VISUAL_USER_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
    const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"

    /** Android 13+ requires an explicit runtime grant before ordinary notifications can be posted. */
    fun notificationPermissionRequired(apiLevel: Int): Boolean = apiLevel >= 33

    fun requiredPermissions(apiLevel: Int): List<String> = when {
        apiLevel >= 34 -> listOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
        apiLevel >= 33 -> listOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        apiLevel >= 29 -> listOf(READ_EXTERNAL_STORAGE)
        else -> listOf(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE)
    }


    /** Media collections that Android currently permits this app to query. */
    fun visibleMediaTypes(apiLevel: Int, grantedPermissions: Set<String>): Set<String> = when {
        apiLevel < 33 -> if (READ_EXTERNAL_STORAGE in grantedPermissions) setOf("IMAGE", "VIDEO") else emptySet()
        else -> buildSet {
            val selectedAccess = apiLevel >= 34 && READ_MEDIA_VISUAL_USER_SELECTED in grantedPermissions
            if (READ_MEDIA_IMAGES in grantedPermissions || selectedAccess) add("IMAGE")
            if (READ_MEDIA_VIDEO in grantedPermissions || selectedAccess) add("VIDEO")
        }
    }

    /** Collections with broad grants remain safe to retain if a transient provider scan fails. */
    fun fullyGrantedMediaTypes(apiLevel: Int, grantedPermissions: Set<String>): Set<String> = when {
        apiLevel < 33 -> if (READ_EXTERNAL_STORAGE in grantedPermissions) setOf("IMAGE", "VIDEO") else emptySet()
        else -> buildSet {
            if (READ_MEDIA_IMAGES in grantedPermissions) add("IMAGE")
            if (READ_MEDIA_VIDEO in grantedPermissions) add("VIDEO")
        }
    }

    /** Selected-only collections are unsafe to show if their current allow-list scan failed. */
    fun restrictedMediaTypesWithIncompleteScan(
        completedTypes: Set<String>,
        visibleTypes: Set<String>,
        fullyGrantedTypes: Set<String>,
    ): Set<String> = (visibleTypes - completedTypes) - fullyGrantedTypes

    /**
     * Returns stale collections whose old cached rows must be invalidated after a scan.
     * Inaccessible collections are always hidden; a selected-media collection is also hidden
     * when its live allow-list could not be re-read. Broadly granted collections may retain rows
     * after transient provider failures.
     */
    fun mediaTypesToInvalidate(
        completedTypes: Set<String>,
        visibleTypes: Set<String>,
        fullyGrantedTypes: Set<String>,
    ): Set<String> = buildSet {
        addAll(setOf("IMAGE", "VIDEO") - visibleTypes)
        addAll(restrictedMediaTypesWithIncompleteScan(completedTypes, visibleTypes, fullyGrantedTypes))
    }

    /** A denied permission with no rationale after a prior request should route to Settings. */
    fun shouldOpenAppSettings(
        hasRequestedBefore: Boolean,
        deniedPermissions: Set<String>,
        permissionsWithRationale: Set<String>,
    ): Boolean = hasRequestedBefore && deniedPermissions.isNotEmpty() &&
        deniedPermissions.none { it in permissionsWithRationale }

    /**
     * Photo Picker rows are governed by their persisted per-URI grant, not the broad library
     * permission snapshot. MediaStore rows must match the currently visible collection allow-list.
     */
    fun canDisplayMediaItem(
        sourceType: String,
        mediaType: String,
        accessLevel: MediaAccessLevel,
        partialSnapshotReady: Boolean,
        grantedMediaTypes: Set<String>,
    ): Boolean {
        if (sourceType == "PICKER") return true
        if (accessLevel == MediaAccessLevel.DENIED) return false
        if (accessLevel == MediaAccessLevel.PARTIAL && !partialSnapshotReady) return false
        return mediaType in grantedMediaTypes
    }

    /** Cached device-media rows must never be rendered after all media permissions are revoked. */
    fun canDisplayCachedMedia(accessLevel: MediaAccessLevel): Boolean = accessLevel != MediaAccessLevel.DENIED

    fun resolveAccess(apiLevel: Int, grantedPermissions: Set<String>): MediaAccessLevel {
        if (apiLevel < 33) {
            return if (READ_EXTERNAL_STORAGE in grantedPermissions) MediaAccessLevel.FULL else MediaAccessLevel.DENIED
        }
        val hasImages = READ_MEDIA_IMAGES in grantedPermissions
        val hasVideos = READ_MEDIA_VIDEO in grantedPermissions
        if (hasImages && hasVideos) return MediaAccessLevel.FULL
        if (apiLevel >= 34 && READ_MEDIA_VISUAL_USER_SELECTED in grantedPermissions) return MediaAccessLevel.PARTIAL
        return if (hasImages || hasVideos) MediaAccessLevel.PARTIAL else MediaAccessLevel.DENIED
    }
}
