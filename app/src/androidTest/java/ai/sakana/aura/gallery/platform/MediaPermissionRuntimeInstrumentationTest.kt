package ai.sakana.aura.gallery.platform

import android.content.pm.PackageManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Read-only instrumentation checks for Android's installed media permission state.
 *
 * Grant/revoke operations are performed by tools/run-media-permission-instrumentation.sh
 * from the host shell, between separate instrumentation invocations. The test process
 * never changes permissions for its own target package.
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

    /**
     * Invoked by the host controller once for each permission state. The controller
     * returns only after each instrumentation process exits, then changes PackageManager
     * permission state from the host before launching the next invocation.
     */
    @Test
    fun hostConfiguredGrantStateMatchesPolicy() {
        assumeTrue("This instrumentation contract targets Android 13 and newer", Build.VERSION.SDK_INT >= 33)
        val arguments = InstrumentationRegistry.getArguments()
        val expectedAccessName = arguments.getString("expectedAccess")
        assumeTrue(
            "Run this state assertion through the host permission controller",
            !expectedAccessName.isNullOrBlank(),
        )

        val expectedAccess = runCatching { MediaAccessLevel.valueOf(expectedAccessName!!) }
            .getOrElse { throw AssertionError("Unsupported expectedAccess argument: $expectedAccessName") }
        val granted = grantedMediaPermissions()
        val grantedNames = granted.mapTo(mutableSetOf()) { it.substringAfterLast('.') }

        assertEquals(
            "Actual PackageManager grants must match the host-configured state",
            argumentSet(arguments.getString("expectedGrantedPermissions")),
            grantedNames,
        )
        assertEquals(expectedAccess, MediaPermissionPolicy.resolveAccess(Build.VERSION.SDK_INT, granted))
        assertEquals(
            argumentSet(arguments.getString("expectedVisibleTypes")),
            MediaPermissionPolicy.visibleMediaTypes(Build.VERSION.SDK_INT, granted),
        )
        assertEquals(
            argumentSet(arguments.getString("expectedFullyGrantedTypes")),
            MediaPermissionPolicy.fullyGrantedMediaTypes(Build.VERSION.SDK_INT, granted),
        )
    }

    private fun argumentSet(value: String?): Set<String> =
        value.orEmpty()
            .split(',')
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toSet()

    private fun grantedMediaPermissions(): Set<String> = supportedMediaPermissions()
        .filterTo(mutableSetOf()) { permission ->
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        }
}