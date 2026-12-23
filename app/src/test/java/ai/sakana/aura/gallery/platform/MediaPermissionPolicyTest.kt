package ai.sakana.aura.gallery.platform

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaPermissionPolicyTest {
    @Test
    fun `notifications require runtime permission on Android 13 and newer only`() {
        assertEquals(false, MediaPermissionPolicy.notificationPermissionRequired(32))
        assertEquals(true, MediaPermissionPolicy.notificationPermissionRequired(33))
        assertEquals(true, MediaPermissionPolicy.notificationPermissionRequired(36))
    }

    @Test
    fun `api 32 requests legacy external storage permission`() {
        assertEquals(listOf("android.permission.READ_EXTERNAL_STORAGE"), MediaPermissionPolicy.requiredPermissions(32))
    }

    @Test
    fun `api 28 requests read and write permissions for legacy MediaStore export`() {
        assertEquals(
            listOf(
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE",
            ),
            MediaPermissionPolicy.requiredPermissions(28),
        )
    }

    @Test
    fun `api 33 requests both image and video permissions`() {
        assertEquals(
            listOf("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO"),
            MediaPermissionPolicy.requiredPermissions(33),
        )
    }

    @Test
    fun `api 34 and newer request image video and selected media permissions`() {
        assertEquals(
            listOf(
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
            ),
            MediaPermissionPolicy.requiredPermissions(34),
        )
    }

    @Test
    fun `both image and video grants mean full access`() {
        assertEquals(
            MediaAccessLevel.FULL,
            MediaPermissionPolicy.resolveAccess(34, setOf(
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO",
            )),
        )
    }

    @Test
    fun `one media grant without selected media grant is partial access`() {
        assertEquals(
            MediaAccessLevel.PARTIAL,
            MediaPermissionPolicy.resolveAccess(33, setOf("android.permission.READ_MEDIA_IMAGES")),
        )
    }

    @Test
    fun `selected media grant is partial access`() {
        assertEquals(
            MediaAccessLevel.PARTIAL,
            MediaPermissionPolicy.resolveAccess(34, setOf("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")),
        )
    }

    @Test
    fun `api 36 requests selected media permission`() {
        assertEquals(
            listOf(
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
            ),
            MediaPermissionPolicy.requiredPermissions(36),
        )
    }

    @Test
    fun `broad full media grants take precedence over selected media grant`() {
        assertEquals(
            MediaAccessLevel.FULL,
            MediaPermissionPolicy.resolveAccess(
                36,
                setOf(
                    "android.permission.READ_MEDIA_IMAGES",
                    "android.permission.READ_MEDIA_VIDEO",
                    "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
                ),
            ),
        )
    }

    @Test
    fun `api 34 downgrade from full to one broad media permission is partial`() {
        assertEquals(
            MediaAccessLevel.PARTIAL,
            MediaPermissionPolicy.resolveAccess(34, setOf("android.permission.READ_MEDIA_IMAGES")),
        )
    }

    @Test
    fun `revoking all media grants returns denied`() {
        assertEquals(MediaAccessLevel.DENIED, MediaPermissionPolicy.resolveAccess(34, emptySet()))
    }

    @Test
    fun `revoked access hides cached media while partial and full grants may display it`() {
        assertEquals(false, MediaPermissionPolicy.canDisplayCachedMedia(MediaAccessLevel.DENIED))
        assertEquals(true, MediaPermissionPolicy.canDisplayCachedMedia(MediaAccessLevel.PARTIAL))
        assertEquals(true, MediaPermissionPolicy.canDisplayCachedMedia(MediaAccessLevel.FULL))
    }


    @Test
    fun `api 33 image-only grant never exposes cached video rows`() {
        val types = MediaPermissionPolicy.visibleMediaTypes(33, setOf(MediaPermissionPolicy.READ_MEDIA_IMAGES))
        assertEquals(setOf("IMAGE"), types)
        assertEquals(setOf("IMAGE"), MediaPermissionPolicy.fullyGrantedMediaTypes(33, setOf(MediaPermissionPolicy.READ_MEDIA_IMAGES)))
    }

    @Test
    fun `selected-media permission allows both collections but is not a broad grant`() {
        val selected = setOf(MediaPermissionPolicy.READ_MEDIA_VISUAL_USER_SELECTED)
        assertEquals(setOf("IMAGE", "VIDEO"), MediaPermissionPolicy.visibleMediaTypes(34, selected))
        assertEquals(emptySet<String>(), MediaPermissionPolicy.fullyGrantedMediaTypes(34, selected))
    }

    @Test
    fun `full media grants are retained during a transient scan failure`() {
        val full = setOf(MediaPermissionPolicy.READ_MEDIA_IMAGES, MediaPermissionPolicy.READ_MEDIA_VIDEO)
        assertEquals(setOf("IMAGE", "VIDEO"), MediaPermissionPolicy.fullyGrantedMediaTypes(36, full))
    }



    @Test
    fun `selected-media scan failures are surfaced instead of trusting cached rows`() {
        assertEquals(
            setOf("IMAGE"),
            MediaPermissionPolicy.restrictedMediaTypesWithIncompleteScan(
                completedTypes = setOf("VIDEO"),
                visibleTypes = setOf("IMAGE", "VIDEO"),
                fullyGrantedTypes = emptySet(),
            ),
        )
    }

    @Test
    fun `selected-media collection is invalidated if its live allow-list scan fails`() {
        assertEquals(
            setOf("IMAGE"),
            MediaPermissionPolicy.mediaTypesToInvalidate(
                completedTypes = setOf("VIDEO"),
                visibleTypes = setOf("IMAGE", "VIDEO"),
                fullyGrantedTypes = setOf("VIDEO"),
            ),
        )
    }

    @Test
    fun `fully granted collection is retained if its provider scan fails`() {
        assertEquals(
            emptySet<String>(),
            MediaPermissionPolicy.mediaTypesToInvalidate(
                completedTypes = emptySet(),
                visibleTypes = setOf("IMAGE", "VIDEO"),
                fullyGrantedTypes = setOf("IMAGE", "VIDEO"),
            ),
        )
    }

    @Test
    fun `first permission denial does not route directly to settings`() {
        assertEquals(
            false,
            MediaPermissionPolicy.shouldOpenAppSettings(
                hasRequestedBefore = false,
                deniedPermissions = setOf(MediaPermissionPolicy.READ_MEDIA_IMAGES),
                permissionsWithRationale = emptySet(),
            ),
        )
    }

    @Test
    fun `denial with rationale allows another permission request`() {
        assertEquals(
            false,
            MediaPermissionPolicy.shouldOpenAppSettings(
                hasRequestedBefore = true,
                deniedPermissions = setOf(MediaPermissionPolicy.READ_MEDIA_IMAGES),
                permissionsWithRationale = setOf(MediaPermissionPolicy.READ_MEDIA_IMAGES),
            ),
        )
    }

    @Test
    fun `repeated denial without rationale routes to app settings`() {
        assertEquals(
            true,
            MediaPermissionPolicy.shouldOpenAppSettings(
                hasRequestedBefore = true,
                deniedPermissions = setOf(MediaPermissionPolicy.READ_MEDIA_IMAGES),
                permissionsWithRationale = emptySet(),
            ),
        )
    }

    @Test
    fun `no grant is denied`() {
        assertEquals(MediaAccessLevel.DENIED, MediaPermissionPolicy.resolveAccess(36, emptySet()))
    }
    @Test
    fun pickerItemsRemainVisibleWithoutBroadLibraryPermission() {
        assertEquals(
            true,
            MediaPermissionPolicy.canDisplayMediaItem(
                sourceType = "PICKER",
                mediaType = "IMAGE",
                accessLevel = MediaAccessLevel.DENIED,
                partialSnapshotReady = false,
                grantedMediaTypes = emptySet(),
            ),
        )
    }

    @Test
    fun pickerItemsRemainVisibleWhilePartialLibrarySnapshotRefreshes() {
        assertEquals(
            true,
            MediaPermissionPolicy.canDisplayMediaItem(
                sourceType = "PICKER",
                mediaType = "VIDEO",
                accessLevel = MediaAccessLevel.PARTIAL,
                partialSnapshotReady = false,
                grantedMediaTypes = setOf("IMAGE"),
            ),
        )
    }

    @Test
    fun mediaStoreItemsRemainBoundToCurrentPermissionSnapshot() {
        assertEquals(
            false,
            MediaPermissionPolicy.canDisplayMediaItem(
                sourceType = "MEDIA_STORE",
                mediaType = "VIDEO",
                accessLevel = MediaAccessLevel.PARTIAL,
                partialSnapshotReady = true,
                grantedMediaTypes = setOf("IMAGE"),
            ),
        )
        assertEquals(
            false,
            MediaPermissionPolicy.canDisplayMediaItem(
                sourceType = "MEDIA_STORE",
                mediaType = "IMAGE",
                accessLevel = MediaAccessLevel.DENIED,
                partialSnapshotReady = true,
                grantedMediaTypes = setOf("IMAGE"),
            ),
        )
        assertEquals(
            true,
            MediaPermissionPolicy.canDisplayMediaItem(
                sourceType = "MEDIA_STORE",
                mediaType = "IMAGE",
                accessLevel = MediaAccessLevel.PARTIAL,
                partialSnapshotReady = true,
                grantedMediaTypes = setOf("IMAGE"),
            ),
        )
    }

}
