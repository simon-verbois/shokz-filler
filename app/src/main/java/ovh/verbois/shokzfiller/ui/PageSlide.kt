package ovh.verbois.shokzfiller.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged

/** How a page takes the place of another, as in Inkora. */
internal val PAGE_SLIDE = tween<Float>(310, easing = EaseInOut)

/**
 * The pages being drawn, side by side, and which one to look at: at rest a single one, while
 * sliding also those on the way out. The new page goes next to the current one, on the side it has
 * in the bar, whatever lies between them.
 */
internal class PageStrip(index: Int) {
    var current by mutableStateOf(index)
        private set

    /** Place of each page, in widths. */
    val places = mutableStateMapOf(index to 0)

    fun show(index: Int, slide: Boolean = true) {
        if (index == current) return
        val here = places.getValue(current)
        when {
            !slide -> {
                places.clear()
                places[index] = here
            }
            // Still on its way out: just go back to it.
            index in places -> Unit
            else -> {
                val step = if (index > current) 1 else -1
                // Beyond the pages still leaving on that side, which would otherwise vanish at once.
                places[index] = generateSequence(here + step) { it + step }.first { it !in places.values }
            }
        }
        current = index
    }

    /** The others have left the screen. */
    fun settle() {
        places.keys.retainAll(setOf(current))
    }
}

/**
 * Shows page [index], sliding from the previous one along with the lens of the bar. The lights
 * behind the pages stay still, see [LocalPaneShift]. Without [slide], pages replace each other.
 */
@Composable
internal fun PageSlide(index: Int, slide: Boolean, modifier: Modifier = Modifier, page: @Composable (Int) -> Unit) {
    val strip = remember { PageStrip(index) }
    val camera = remember { Animatable(0f) }
    var width by remember { mutableStateOf(0) }
    strip.show(index, slide)
    LaunchedEffect(index) {
        camera.animateTo(strip.places.getValue(index).toFloat(), PAGE_SLIDE)
        strip.settle()
    }
    Box(modifier.onSizeChanged { width = it.width }) {
        strip.places.keys.sorted().forEach { i ->
            key(i) {
                val shift: () -> Offset =
                    remember {
                        {
                            val place = strip.places[i]
                            if (place == null || strip.places.size < 2) Offset.Zero else Offset((place - camera.value) * width, 0f)
                        }
                    }
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        translationX = shift().x
                        clip = translationX != 0f
                    },
                ) {
                    CompositionLocalProvider(LocalPaneShift provides shift) { page(i) }
                }
            }
        }
    }
}
