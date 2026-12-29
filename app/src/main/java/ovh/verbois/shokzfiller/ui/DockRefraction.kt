package ovh.verbois.shokzfiller.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

private const val SAMPLE_SCALE = 0.5f

@Composable
internal fun rememberDockRefraction(enabled: Boolean): DockRefraction? {
    if (!enabled || Build.VERSION.SDK_INT < 33 || !LocalView.current.isHardwareAccelerated) return null
    val page = rememberGraphicsLayer()
    val band = rememberGraphicsLayer()
    return remember(page, band) { DockRefraction(page, band) }
}

/** Reuse the page's display list and filter only a half-resolution strip behind the dock. */
internal class DockRefraction(private val page: GraphicsLayer, private val band: GraphicsLayer) {
    private var pageOrigin by mutableStateOf(Offset.Zero)
    private var dockOrigin by mutableStateOf(Offset.Zero)

    val source: Modifier = Modifier
        .onGloballyPositioned { pageOrigin = it.positionInRoot() }
        .drawWithContent {
            page.record { this@drawWithContent.drawContent() }
            drawLayer(page)
        }

    val backdrop: Modifier = if (Build.VERSION.SDK_INT >= 33) runtimeBackdrop() else Modifier

    @RequiresApi(33)
    private fun runtimeBackdrop(): Modifier = Modifier
        .onGloballyPositioned { dockOrigin = it.positionInRoot() }
        .drawWithCache {
            val width = size.width * SAMPLE_SCALE
            val height = size.height * SAMPLE_SCALE
            val sampled = IntSize(ceil(width).toInt(), ceil(height).toInt())
            val shader = RuntimeShader(DOCK_SHADER)
            shader.setFloatUniform("extent", width, height)
            shader.setFloatUniform("rim", 12.dp.toPx() * SAMPLE_SCALE)
            shader.setFloatUniform("bend", 7.dp.toPx() * SAMPLE_SCALE)
            shader.setFloatUniform("softness", 2.dp.toPx() * SAMPLE_SCALE)
            band.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "background").asComposeRenderEffect()

            // This display list references the live page layer. Only the crop changes here.
            var recordedOffset = Offset.Unspecified
            onDrawBehind {
                if (page.size == IntSize.Zero || sampled.width == 0 || sampled.height == 0) return@onDrawBehind
                val sourceOffset = dockOrigin - pageOrigin
                if (recordedOffset != sourceOffset) {
                    band.record(size = sampled) {
                        scale(SAMPLE_SCALE, pivot = Offset.Zero) {
                            translate(-sourceOffset.x, -sourceOffset.y) { drawLayer(page) }
                        }
                    }
                    recordedOffset = sourceOffset
                }
                scale(1f / SAMPLE_SCALE, pivot = Offset.Zero) { drawLayer(band) }
            }
        }
}

// The curvature increases towards the edge of the capsule, as in Vigie's displacement map.
private const val DOCK_SHADER = """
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
        float pull = clamp(1.0 + distance / rim, 0.0, 1.0);
        float2 uv = p - normal * (bend * pull * pull);
        float2 blur = float2(0.7, 1.0) * softness;
        half4 color = background.eval(uv) * 0.5
            + (background.eval(uv - blur) + background.eval(uv + blur)) * 0.25;
        return color * half(edge);
    }
"""
