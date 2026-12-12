package ai.sakana.aura.gallery.presentation

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.domain.model.MediaItem
import java.util.Locale

/**
 * Shared photo/video grid tile and video-frame rendering used by the gallery and AI Sets.
 * Thumbnail decode/cache behavior remains unchanged; the cache lives in GalleryGridPerformance.
 */

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaGridTile(item: MediaItem, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).background(AuraTokens.Surface1)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = if (selected) "Deselect image" else "Select image",
                onLongClick = onLongClick,
            )
            .drawBehind { if (selected) drawRect(AuraTokens.Safelight, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())) },
    ) {
        if (item.isVideo) {
            VideoFrameThumbnail(item = item, modifier = Modifier.fillMaxSize())
        } else {
            val context = LocalContext.current
            val imageRequest = remember(item.contentUri) {
                ImageRequest.Builder(context)
                    .data(item.contentUri.toUri())
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = item.displayName ?: "Photo",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (item.isVideo) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(5.dp).clip(RoundedCornerShape(5.dp))
                    .background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                Text(durationLabel(item.durationMillis), color = Color.White, fontFamily = JetBrainsMono, fontSize = 9.sp)
            }
        } else if (item.isFavorite) {
            Icon(Icons.Outlined.Favorite, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(15.dp))
        }
        if (selected) {
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).background(AuraTokens.Safelight, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Check, null, tint = AuraTokens.InkOnAccent, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
internal fun VideoFrameThumbnail(item: MediaItem, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cacheKey = remember(item.contentUri, item.dateModifiedEpochMillis, item.sizeBytes) {
        videoThumbnailCacheKey(item)
    }
    val bitmap by produceState<Bitmap?>(
        initialValue = GalleryVideoThumbnailCache.get(cacheKey),
        key1 = cacheKey,
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                GalleryVideoThumbnailDecodeGate.withPermit {
                    // Another visible/recomposed tile may have populated the cache while this
                    // request waited for a native decoder slot.
                    GalleryVideoThumbnailCache.get(cacheKey)
                        ?: decodeVideoFrame(context, item.contentUri.toUri())?.also { thumbnail ->
                            GalleryVideoThumbnailCache.put(cacheKey, thumbnail)
                        }
                }
            }
        }
    }
    if (bitmap != null) {
        Image(bitmap = bitmap!!.asImageBitmap(), contentDescription = item.displayName ?: "Video thumbnail", modifier = modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(AuraTokens.Surface2), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Videocam, null, tint = AuraTokens.PaperFaint, modifier = Modifier.size(30.dp))
        }
    }
}

internal fun decodeVideoFrame(context: Context, uri: Uri): Bitmap? {
    val retriever = MediaMetadataRetriever()
    val thumbnailMaxDimensionPx = 360
    return try {
        retriever.setDataSource(context, uri)
        if (Build.VERSION.SDK_INT >= 27) {
            retriever.getScaledFrameAtTime(
                0L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                thumbnailMaxDimensionPx,
                thumbnailMaxDimensionPx,
            )
        } else {
            retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?.let { frame ->
                    val scale = minOf(1f, thumbnailMaxDimensionPx.toFloat() / maxOf(frame.width, frame.height))
                    if (scale < 1f) Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1), (frame.height * scale).toInt().coerceAtLeast(1), true).also { frame.recycle() }
                    else frame
                }
        }
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

internal fun durationLabel(durationMillis: Long): String {
    val totalSeconds = (durationMillis / 1_000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(Locale.US, "%02d:%02d", minutes, seconds)
}


/** Toggles a gallery item in the multi-select set used by long-press and subsequent taps. */
internal fun toggleMediaSelection(selectedUris: Set<String>, contentUri: String): Set<String> =
    if (contentUri in selectedUris) selectedUris - contentUri else selectedUris + contentUri
