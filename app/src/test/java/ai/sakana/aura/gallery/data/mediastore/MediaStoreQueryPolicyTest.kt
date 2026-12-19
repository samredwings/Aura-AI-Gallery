package ai.sakana.aura.gallery.data.mediastore

import android.content.ContentResolver
import android.os.Build
import android.provider.MediaStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MediaStoreQueryPolicyTest {
    @Test
    @Config(sdk = [29])
    fun `legacy Android keeps the default MediaStore query`() {
        assertNull(MediaStoreQueryPolicy.buildQueryArgs(29))
    }

    @Test
    @Config(sdk = [34])
    fun `Android 11 and newer query includes system trashed media`() {
        val args = MediaStoreQueryPolicy.buildQueryArgs(34)!!

        assertEquals(MediaStore.MATCH_INCLUDE, args.getInt(MediaStore.QUERY_ARG_MATCH_TRASHED))
        assertEquals(
            MediaStore.MediaColumns.DATE_ADDED + " DESC",
            args.getString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER),
        )
    }
}
