package ai.sakana.aura.gallery.data.mediastore

import android.content.ContentResolver
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore

/** Query arguments that keep Android-owned trash visible for Room reconciliation. */
internal object MediaStoreQueryPolicy {
    fun buildQueryArgs(apiLevel: Int): Bundle? {
        if (apiLevel < Build.VERSION_CODES.R) return null
        return Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, MediaStore.MediaColumns.DATE_ADDED + " DESC")
        }
    }
}
