package ovh.verbois.shokzfiller.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

private const val SAMPLE_SCALE = 0.5f

@Composable
internal fun rememberRefraction(enabled: Boolean = true): Refraction? {
    if (!enabled || Build.VERSION.SDK_INT < 33 || !LocalView.current.isHardwareAccelerated) return null
    val page = rememberGraphicsLayer()
    return remember(page) { Refraction(page) }
}

/** What the panes of a floating bar bend, for those that may. */
internal val LocalRefraction = compositionLocalOf<Refraction?> { null }

/** Reuse the page's display list and filter only a half-resolution strip behind each pane. */
internal class Refraction(private val page: GraphicsLayer) {
    private var source by mutableStateOf<LayoutCoordinates?>(null)

    /** Goes on what passes behind the panes. */
    val behind: Modifier = Modifier
        .onPlaced { source = it }
        .drawWithContent {
            page.record { this@drawWithContent.drawContent() }
            drawLayer(page)
        }

    /** Goes on a pane. */
    @RequiresApi(33)
    @Composable
    fun pane(): Modifier {
        // Relative to the page: nothing is recorded again while both slide together.
        var place by remember { mutableStateOf(Offset.Unspecified) }
        return Modifier
            .onGloballyPositioned { pane -> source?.takeIf { it.isAttached }?.let { place = it.localPositionOf(pane, Offset.Zero) } }
            .drawWithCache {
                val width = size.width * SAMPLE_SCALE
                val height = size.height * SAMPLE_SCALE
                val sampled = IntSize(ceil(width).toInt(), ceil(height).toInt())
                val shader = RuntimeShader(GLASS_SHADER)
                shader.setFloatUniform("extent", width, height)
                shader.setFloatUniform("rim", 18.dp.toPx() * SAMPLE_SCALE)
                shader.setFloatUniform("bend", 18.dp.toPx() * SAMPLE_SCALE)
                shader.setFloatUniform("softness", 5.dp.toPx() * SAMPLE_SCALE)
                val band = obtainGraphicsLayer()
                band.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "background").asComposeRenderEffect()

                // This display list references the live page layer. Only the crop changes here.
                var recorded = Offset.Unspecified
                onDrawBehind {
                    if (place == Offset.Unspecified || page.size == IntSize.Zero || sampled.width == 0 || sampled.height == 0) return@onDrawBehind
                    if (recorded != place) {
                        band.record(size = sampled) {
                            scale(SAMPLE_SCALE, pivot = Offset.Zero) {
                                translate(-place.x, -place.y) { drawLayer(page) }
                            }
                        }
                        recorded = place
                    }
                    scale(1f / SAMPLE_SCALE, pivot = Offset.Zero) { drawLayer(band) }
                }
            }
    }
}

// The bevel and colours of Arche's glass, at half resolution. Bright rows are toned down harder, as under
// the labels of Inkora: text stays readable over them.
private const val GLASS_SHADER = """
    uniform shader background;
    uniform float2 extent;
    uniform float rim;
    uniform float bend;
    uniform float softness;

    half4 main(float2 p) {
        float2 center = extent * 0.5;
        float radius = min(center.x, center.y);
        float2 d = p - center;
        float2 q = abs(d) - (center - radius);
        float2 outer = max(q, 0.0);
        float distance = length(outer) + min(max(q.x, q.y), 0.0) - radius;
        float edge = 1.0 - smoothstep(-0.5, 0.5, distance);
        if (edge <= 0.0) return half4(0.0);
        float2 normal = sign(d) * outer / max(length(outer), 0.001);
        // Flat in the middle, steep at the very edge.
        float x = clamp(1.0 + distance / rim, 0.0, 1.0);
        float2 offset = -normal * bend * (1.0 - sqrt(1.0 - x * x * 0.985));

        // A golden-angle disc: letters blur instead of showing twice.
        half4 color = half4(0.0);
        for (int i = 0; i < 12; i++) {
            float angle = float(i) * 2.39996;
            float2 tap = sqrt((float(i) + 0.5) / 12.0) * softness * float2(cos(angle), sin(angle));
            color += background.eval(p + offset + tap);
        }
        color /= 12.0;
        half luma = dot(color.rgb, half3(0.299, 0.587, 0.114));
        color.rgb = mix(half3(luma), color.rgb, 1.6) * (1.0 - 0.67 * luma) * 1.15 + half3(0.016, 0.022, 0.035);
        color.rgb = clamp(color.rgb, half3(0.0), half3(color.a));
        return color * half(edge);
    }
"""
