package ir.thepoo7an.north.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ir.thepoo7an.north.ui.theme.NorthColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The most recent photo North saved, shown on the gallery button so the last shot is one tap
 * away. [refreshKey] is bumped after a capture; the query itself is cheap (one row, one
 * thumbnail) but still runs off the main thread.
 */
@Composable
fun LastPhotoThumbnail(
    refreshKey: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 50.dp,
) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(refreshKey) {
        val next = withContext(Dispatchers.IO) { loadLatestThumb(context) }
        bitmap = next
    }

    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(NorthColors.SurfaceHigh)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(NorthIcons.Library, stringResourceGallery(), tint = NorthColors.Cream,
                modifier = Modifier.size(size * 0.44f))
        }
    }
}

@Composable
private fun stringResourceGallery(): String =
    androidx.compose.ui.res.stringResource(ir.thepoo7an.north.R.string.gallery)

/** Newest item under Pictures/North, or null when the gallery has none yet. */
private fun loadLatestThumb(context: Context): Bitmap? = runCatching {
    val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    context.contentResolver.query(
        collection,
        arrayOf(MediaStore.Images.Media._ID),
        "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
        arrayOf("%Pictures/North%"),
        "${MediaStore.Images.Media.DATE_ADDED} DESC",
    )?.use { c ->
        if (!c.moveToFirst()) return@runCatching null
        val id = c.getLong(0)
        val item = Uri.withAppendedPath(collection, id.toString())
        // loadThumbnail works from API 29 and handles the orientation metadata for us.
        context.contentResolver.loadThumbnail(item, Size(144, 144), null)
    }
}.getOrNull()
