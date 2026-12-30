package ovh.verbois.shokzfiller.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.data.Cover
import ovh.verbois.shokzfiller.data.CoverStore

private data class ArtworkKey(val store: CoverStore, val generation: Int, val cover: String, val size: Int)

/** Only display-sized bitmaps are kept in memory. */
private val decoded =
    object : LruCache<ArtworkKey, ImageBitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: ArtworkKey, value: ImageBitmap) = value.width * value.height * 4
    }

private val placeholder = Brush.linearGradient(listOf(Color(0xFF2B5F7A), Color(0xFF1E2147)))

/** A square cover, centre-cropped; [overlay] is drawn above it. */
@Composable
fun Artwork(
    app: ShokzApp,
    cover: Cover?,
    modifier: Modifier = Modifier,
    size: Dp = 60.dp,
    shape: Shape = RoundedCornerShape(size / 4),
    overlay: @Composable () -> Unit = {},
) {
    val pixels = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
    val store = app.covers
    val cacheKey = cover?.let { ArtworkKey(store, store.generation, it.key, pixels) }
    var image by remember(cacheKey) { mutableStateOf(cacheKey?.let(decoded::get)) }
    LaunchedEffect(cacheKey) {
        if (cover == null || cacheKey == null || image != null) return@LaunchedEffect
        val bytes = store.load(cover) ?: return@LaunchedEffect
        val thumbnail = withContext(Dispatchers.Default) { decodeThumbnail(bytes, pixels) }
        if (thumbnail != null && cacheKey.generation == store.generation) {
            decoded.put(cacheKey, thumbnail)
            image = thumbnail
        }
    }
    Box(
        modifier.size(size).clip(shape).background(placeholder),
        contentAlignment = Alignment.Center,
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        overlay()
    }
}

/** The cover as a bitmap for Android's media controls, or null when there is none. */
suspend fun loadArtwork(app: ShokzApp, covers: List<Cover>, pixels: Int): Bitmap? {
    for (cover in covers) {
        val bytes = app.covers.load(cover) ?: continue
        withContext(Dispatchers.Default) { decodeThumbnail(bytes, pixels) }?.let { return it.asAndroidBitmap() }
    }
    return null
}

/** Subsample before allocating pixels, then crop and scale in one pass. */
private fun decodeThumbnail(bytes: ByteArray, pixels: Int): ImageBitmap? {
    val options = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        inSampleSize = 1
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    val side = minOf(options.outWidth, options.outHeight)
    if (side <= 0) return null
    while (side / options.inSampleSize / 2 >= pixels) options.inSampleSize *= 2
    // Also cap allocations for unusually wide or tall artwork.
    val longest = maxOf(options.outWidth, options.outHeight)
    while (longest / options.inSampleSize > pixels * 4) options.inSampleSize *= 2

    options.inJustDecodeBounds = false
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
    val crop = minOf(bitmap.width, bitmap.height)
    val scale = minOf(1f, pixels.toFloat() / crop)
    val transform = Matrix().apply { setScale(scale, scale) }
    return Bitmap.createBitmap(
        bitmap, (bitmap.width - crop) / 2, (bitmap.height - crop) / 2, crop, crop, transform, true,
    ).asImageBitmap()
}
