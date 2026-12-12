package ai.sakana.aura.gallery.presentation

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.io.File
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import ai.sakana.aura.gallery.domain.model.MediaItem
import ai.sakana.aura.gallery.platform.MediaAccessLevel
import ai.sakana.aura.gallery.platform.MediaPermissionPolicy

internal fun readGrantedMediaTypes(context: Context): Set<String> {
    val granted = MediaPermissionPolicy.requiredPermissions(Build.VERSION.SDK_INT).filter {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }.toSet()
    return MediaPermissionPolicy.visibleMediaTypes(Build.VERSION.SDK_INT, granted)
}

internal fun readMediaAccess(context: Context): MediaAccessLevel {
    val granted = MediaPermissionPolicy.requiredPermissions(Build.VERSION.SDK_INT).filter {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }.toSet()
    return MediaPermissionPolicy.resolveAccess(Build.VERSION.SDK_INT, granted)
}

internal fun shareMedia(context: Context, items: List<MediaItem>) {
    if (items.isEmpty()) return
    val uris = ArrayList<Uri>().apply { items.forEach { add(toShareableMediaUri(context, it.contentUri.toUri())) } }
    val mimeTypes = items.map { it.mimeType?.takeIf(String::isNotBlank) ?: if (it.isVideo) "video/*" else "image/*" }.distinct()
    val mimeType = when {
        mimeTypes.size == 1 -> mimeTypes.first()
        items.all(MediaItem::isVideo) -> "video/*"
        items.all { !it.isVideo } -> "image/*"
        else -> "*/*"
    }
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply { type = mimeType; putExtra(Intent.EXTRA_STREAM, uris.first()) }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = mimeType; putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
    }.apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newUri(context.contentResolver, "Aura media", uris.first()).also { clip ->
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        }
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(intent, "Share original media (may include location metadata)"),
        )
    }
}

/** Converts Aura-owned private file URIs to grantable content URIs before leaving the app. */
internal fun toShareableMediaUri(context: Context, uri: Uri): Uri {
    if (uri.scheme != ContentResolver.SCHEME_FILE) return uri
    val path = uri.path ?: return uri
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        File(path),
    )
}
