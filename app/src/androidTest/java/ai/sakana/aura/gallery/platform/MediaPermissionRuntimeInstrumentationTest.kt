package ai.sakana.aura.gallery.platform

import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the installed app's real runtime permission grants on API 33+.
 *
 * These tests verify the PackageManager grant snapshot consumed by MediaPermissionPolicy.
 * They do not automate the system consent dialog, selected-photo picker UI, or Settings revocation.
 */
@RunWith(AndroidJUnit4::class)
class MediaPermissionRuntimeInstrumentationTest {
    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private val context
        get() = instrumentation.targetContext

    private fun supportedMediaPermissions(): List<String> = buildList {
        add(MediaPermissionPolicy.READ_MEDIA_IMAGES)
        add(MediaPermissionPolicy.READ_MEDIA_VIDEO)
        if (Build.VERSION.SDK_INT >= 34) {
            add(MediaPermissionPolicy.READ_MEDIA_VISUAL_USER_SELECTED)
        }
    }

    @Before
    fun startFromDeniedMediaAccess() {
        supportedMediaPermissions().forEach { setPermissionGranted(it, false) }
    }

    @After
    fun restoreDeniedMediaAccess() {
        supportedMediaPermissions().forEach { setPermissionGranted(it, false) }
    }

    @Test
    fun installedManifestDeclaresTheRuntimePermissionsRequiredByThisApi() {
        assumeTrue("This instrumentation contract targets Android 13 and newer", Build.VERSION.SDK_INT >= 33)
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val declared = packageInfo.requestedPermissions.orEmpty().toSet()

        MediaPermissionPolicy.requiredPermissions(Build.VERSION.SDK_INT).forEach { permission ->
            assertTrue("Installed manifest must request $permission", permission in declared)
        }
    }

    @Test
    fun actualImageAndVideoGrantsMapToDeniedPartialAndFullAccess() {
        assumeTrue("This instrumentation contract targets Android 13 and newer", Build.VERSION.SDK_INT >= 33)
        assertEquals(MediaAccessLevel.DENIED, currentAccess())

        setPermissionGranted(MediaPermissionPolicy.READ_MEDIA_IMAGES, true)
        assertEquals(MediaAccessLevel.PARTIAL, currentAccess())

        setPermissionGranted(MediaPermissionPolicy.READ_MEDIA_VIDEO, true)
        assertEquals(MediaAccessLevel.FULL, currentAccess())

        setPermissionGranted(MediaPermissionPolicy.READ_MEDIA_IMAGES, false)
        assertEquals(MediaAccessLevel.PARTIAL, currentAccess())

        setPermissionGranted(MediaPermissionPolicy.READ_MEDIA_VIDEO, false)
        assertEquals(MediaAccessLevel.DENIED, currentAccess())
    }

    @Test
    fun selectedVisualMediaGrantAloneRemainsPartialAndIsNotTreatedAsBroadAccess() {
        assumeTrue("Selected visual media access starts on Android 14", Build.VERSION.SDK_INT >= 34)

        setPermissionGranted(MediaPermissionPolicy.READ_MEDIA_VISUAL_USER_SELECTED, true)
        val granted = grantedMediaPermissions()

        assertEquals(MediaAccessLevel.PARTIAL, MediaPermissionPolicy.resolveAccess(Build.VERSION.SDK_INT, granted))
        assertEquals(
            setOf("IMAGE", "VIDEO"),
            MediaPermissionPolicy.visibleMediaTypes(Build.VERSION.SDK_INT, granted),
        )
        assertTrue(MediaPermissionPolicy.fullyGrantedMediaTypes(Build.VERSION.SDK_INT, granted).isEmpty())
    }

    private fun currentAccess(): MediaAccessLevel =
        MediaPermissionPolicy.resolveAccess(Build.VERSION.SDK_INT, grantedMediaPermissions())

    private fun grantedMediaPermissions(): Set<String> = supportedMediaPermissions()
        .filterTo(mutableSetOf()) { permission ->
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        }

    private fun setPermissionGranted(permission: String, granted: Boolean) {
        val action = if (granted) "grant" else "revoke"
        val descriptor = instrumentation.uiAutomation.executeShellCommand(
            "pm $action ${context.packageName} $permission",
        )
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }

        val actual = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        assertEquals("PackageManager grant state for $permission", granted, actual)
    }
}
