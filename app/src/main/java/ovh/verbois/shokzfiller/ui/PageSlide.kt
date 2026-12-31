package ovh.verbois.shokzfiller.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How a page takes the place of another, as in Inkora. */
internal val PAGE_SLIDE = tween<Float>(310, easing = EaseInOut)

/**
 * Where a finger letting go leaves the pages: -1, 0 or 1 page further. [offset] is how far they were
 * pulled, in widths, and [velocity] that of the finger, positive to the right. A flick decides.
 */
internal fun swipeStep(offset: Float, velocity: Float, flick: Float): Int {
    val side = offset.sign.toInt()
    return when {
        abs(velocity) > flick -> if (-velocity.sign.toInt() == side) side else 0
        abs(offset) > 0.5f -> side
        else -> 0
    }
}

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

    /** Brings the neighbour [index] next to the current page, for a finger pulling it in. */
    fun reach(index: Int) {
        val place = places.getValue(current) + if (index > current) 1 else -1
        if (places[index] == place) return
        places.entries.removeAll { it.value == place }
        places[index] = place
    }

    /** The others have left the screen. */
    fun settle() {
        places.keys.retainAll(setOf(current))
    }
}

/**
 * Shows page [index] of [count], sliding from the previous one along with the lens of the bar. The
 * lights behind the pages stay still, see [LocalPaneShift]. A finger pulls the neighbouring page in,
 * on the page itself or past the last of its own tabs, and [onSwipe] is told where it let go. Without
 * [slide], pages replace each other.
 */
@Composable
internal fun PageSlide(
    index: Int,
    count: Int,
    slide: Boolean,
    lens: Animatable<Float, AnimationVector1D>,
    onSwipe: (Int) -> Unit,
    modifier: Modifier = Modifier,
    page: @Composable (Int) -> Unit,
) {
    val strip = remember { PageStrip(index) }
    var camera by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableStateOf(0) }
    // Not snapshot state: only the gestures read them.
    val motion = remember { Motion() }
    val scope = rememberCoroutineScope()
    val pages by rememberUpdatedState(count)
    val sliding by rememberUpdatedState(slide)
    val swiped by rememberUpdatedState(onSwipe)
    val flick = with(LocalDensity.current) { FLICK.toPx() }
    strip.show(index, slide)

    fun here() = strip.places.getValue(strip.current).toFloat()

    suspend fun glide() {
        animate(camera, here(), animationSpec = PAGE_SLIDE) { value, _ -> camera = value }
        strip.settle()
    }

    /** Moves the pages with the finger and returns the part of [dx] they took. */
    fun drag(dx: Float): Float {
        if (!sliding || width == 0) return 0f
        val here = here()
        val low = minOf(camera, if (strip.current > 0) here - 1 else here)
        val high = maxOf(camera, if (strip.current < pages - 1) here + 1 else here)
        val next = (camera - dx / width).coerceIn(low, high)
        if (next == camera) return 0f
        motion.glide?.cancel()
        motion.held = true
        if (next > here && strip.current < pages - 1) strip.reach(strip.current + 1)
        if (next < here && strip.current > 0) strip.reach(strip.current - 1)
        val taken = (camera - next) * width
        camera = next
        scope.launch(start = CoroutineStart.UNDISPATCHED) { lens.snapTo(strip.current + next - here) }
        return taken
    }

    fun release(velocity: Float) {
        if (!motion.held) return
        motion.held = false
        val step = swipeStep(camera - here(), velocity, flick)
        if (step != 0) {
            // The new index starts the slide.
            swiped(strip.current + step)
        } else {
            motion.glide = scope.launch { glide() }
            scope.launch { lens.animateTo(strip.current.toFloat(), LENS_SPRING) }
        }
    }

    LaunchedEffect(index) {
        motion.glide?.cancel()
        motion.glide = scope.launch { glide() }
    }

    // What the tabs of a page cannot scroll any further moves the pages.
    val leftovers = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!motion.held || source != NestedScrollSource.UserInput) return Offset.Zero
                // Coming back, the pages return to rest before anything inside them scrolls.
                val back = (camera - here()) * width
                if (back * available.x <= 0f) return Offset.Zero
                val dx = if (back > 0) minOf(available.x, back) else maxOf(available.x, back)
                return Offset(drag(dx), 0f)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
                if (source == NestedScrollSource.UserInput) Offset(drag(available.x), 0f) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!motion.held) return Velocity.Zero
                release(available.x)
                return Velocity(available.x, 0f)
            }
        }
    }

    Box(
        modifier.onSizeChanged { width = it.width }
            .nestedScroll(leftovers)
            .draggable(
                rememberDraggableState { drag(it) }, Orientation.Horizontal,
                enabled = slide, onDragStopped = { release(it) },
            ),
    ) {
        strip.places.keys.sorted().forEach { i ->
            key(i) {
                val shift: () -> Offset =
                    remember {
                        {
                            val place = strip.places[i]
                            if (place == null || strip.places.size < 2) Offset.Zero else Offset((place - camera) * width, 0f)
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

private class Motion {
    var held = false
    var glide: Job? = null
}

/** Faster than this, a finger turns the page however little it moved. */
private val FLICK = 400.dp
