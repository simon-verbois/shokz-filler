package ovh.verbois.shokzfiller.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import kotlin.math.ceil

/**
 * The page behind the glass: soft lights of colour, as in Arche and Vigie. Drawn once per window
 * size at one pixel per dp, which is plenty for shapes this smooth, then only copied.
 */
class Ambient internal constructor(private val density: Float, width: Int, height: Int) {
    private val page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also(::drawLights)

    /** The same lights, richer: what a pane shows of them. */
    private val behindGlass =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            val colors = ColorMatrix().apply { setSaturation(1.5f) }
            colors.postConcat(ColorMatrix(floatArrayOf(
                1.25f, 0f, 0f, 0f, 6f,
                0f, 1.25f, 0f, 0f, 8f,
                0f, 0f, 1.25f, 0f, 12f,
                0f, 0f, 0f, 1f, 0f)))
            Canvas(it).drawBitmap(page, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(colors) })
        }

    /** The part of the page under something placed at [origin] in the window. */
    fun shader(origin: Offset, glass: Boolean = false): Shader =
        stretch(if (glass) behindGlass else page, origin)

    /** The page under [origin], [stops] giving its opacity from top to bottom: one small texture to copy. */
    fun fade(origin: Offset, size: Size, stops: Array<out Pair<Float, Float>>): Shader {
        val height = (size.height / density).coerceAtLeast(1f)
        val veil =
            LinearGradient(
                0f, 0f, 0f, height,
                IntArray(stops.size) { Color.Black.copy(alpha = stops[it].second).toArgb() },
                FloatArray(stops.size) { stops[it].first },
                Shader.TileMode.CLAMP)
        val strip = Bitmap.createBitmap(ceil(size.width / density).toInt().coerceAtLeast(1), ceil(height).toInt(), Bitmap.Config.ARGB_8888)
        // Outside the block below, where "density" would be the canvas's own.
        val left = -origin.x / density
        val top = -origin.y / density
        Canvas(strip).apply {
            drawBitmap(page, left, top, null)
            drawPaint(Paint().apply {
                shader = veil
                isDither = true
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            })
        }
        return stretch(strip, Offset.Zero)
    }

    private fun stretch(bitmap: Bitmap, origin: Offset): Shader =
        BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(density, density)
                postTranslate(-origin.x, -origin.y)
            })
            if (Build.VERSION.SDK_INT >= 33) filterMode = BitmapShader.FILTER_MODE_LINEAR
        }

    private fun drawLights(bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(PAGE)
        val unit = maxOf(bitmap.width, bitmap.height) / 100f
        val paint = Paint().apply { isDither = true }
        for (light in lights) {
            val reach = light.width * unit
            canvas.save()
            canvas.translate(light.x * bitmap.width, light.y * bitmap.height)
            canvas.scale(1f, light.height / light.width)
            paint.shader =
                RadialGradient(
                    0f, 0f, reach, intArrayOf(light.color, light.color and 0xFFFFFF), floatArrayOf(0f, 0.7f), Shader.TileMode.CLAMP)
            canvas.drawRect(-reach, -reach, reach, reach, paint)
            canvas.restore()
        }
    }

    /** Centre as a part of the page, radii in hundredths of its longest side. */
    private class Light(val x: Float, val y: Float, val width: Float, val height: Float, val color: Int)

    private companion object {
        const val PAGE = 0xFF070A12.toInt()
        val lights =
            listOf(
                Light(0.18f, 0.88f, 30f, 26f, 0x66155E75),
                Light(0.78f, 0.92f, 52f, 46f, 0xD935287A.toInt()),
                Light(0.92f, 0.14f, 34f, 30f, 0x407C3AED),
                Light(0.08f, 0.06f, 48f, 40f, 0xB3155E75.toInt()),
            )
    }
}

// Every page and pane of a window shares one; a rotation or a dialog needs another size.
private val recent = LinkedHashMap<Triple<Float, Int, Int>, Ambient>()

@Composable
fun rememberAmbient(): Ambient {
    val density = LocalDensity.current.density
    val window = LocalWindowInfo.current.containerSize
    val key = Triple(density, ceil(window.width / density).toInt().coerceAtLeast(1), ceil(window.height / density).toInt().coerceAtLeast(1))
    return remember(key) {
        recent.getOrPut(key) {
            if (recent.size >= 3) recent.remove(recent.keys.first())
            Ambient(key.first, key.second, key.third)
        }
    }
}

/** Where this would be without [shift]: what is painted for that place is kept while a bar moves. */
internal fun LayoutCoordinates.restingPlace(shift: () -> Offset): IntOffset =
    (positionInWindow() - shift()).round()

/** Keeps this still in the window while the page around it slides by [shift]. */
internal fun Modifier.still(shift: () -> Offset): Modifier = graphicsLayer { translationX = -shift().x }

/** Paints the page's lights, wherever this is placed in the window. */
@Composable
fun Modifier.ambient(): Modifier {
    val ambient = rememberAmbient()
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    return onGloballyPositioned { origin = it.positionInWindow().round() }
        .drawWithCache {
            val brush = ShaderBrush(ambient.shader(origin.toOffset()))
            onDrawBehind { drawRect(brush) }
        }
}

/**
 * The page painted again over the end of a list, stronger towards the edge of the screen: rows
 * dissolve under the bars without a flat band cutting the lights. No offscreen layer is needed.
 */
@Composable
fun EdgeFade(height: Dp, modifier: Modifier, vararg stops: Pair<Float, Float>) {
    val ambient = rememberAmbient()
    val shift = LocalPaneShift.current
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    Box(
        modifier.fillMaxWidth().height(height)
            .still(shift)
            .onGloballyPositioned { origin = it.positionInWindow().round() }
            .drawWithCache {
                val brush = ShaderBrush(ambient.fade(origin.toOffset(), size, stops))
                onDrawBehind { drawRect(brush) }
            })
}
