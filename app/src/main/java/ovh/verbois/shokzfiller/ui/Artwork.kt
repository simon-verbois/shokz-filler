package ovh.verbois.shokzfiller.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.data.Cover

/** Decoded covers kept in memory, about 16 MB of them. */
private val decoded =
    object : LruCache<String, ImageBitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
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
    val image by
        produceState(cover?.let { decoded[it.key] }, cover?.key) {
            value = cover?.let { decoded[it.key] }
            if (cover == null || value != null) return@produceState
            val bytes = app.covers.load(cover) ?: return@produceState
            value =
                withContext(Dispatchers.Default) {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }?.also { decoded.put(cover.key, it) }
        }
    Box(
        modifier.size(size).clip(shape).background(placeholder),
        contentAlignment = Alignment.Center,
    ) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        overlay()
    }
}
