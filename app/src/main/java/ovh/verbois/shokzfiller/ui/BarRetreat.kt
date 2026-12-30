package ovh.verbois.shokzfiller.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * Sends the tabs of a page away while a list is scrolled down and brings them back on the way up.
 * [threshold] is how many pixels one way it takes; [pinned] keeps them in place.
 */
class BarRetreat(private val threshold: Float, private val pinned: () -> Boolean = { false }) : NestedScrollConnection {
    var away by mutableStateOf(false)
        private set

    private var travel = 0f

    fun show() {
        away = false
        travel = 0f
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // Pulling down brings them back even where nothing is left to scroll, or a short list would keep them away.
        val moved = if (consumed.y != 0f) consumed.y else available.y.coerceAtLeast(0f)
        if (moved * travel < 0) travel = 0f
        travel += moved
        if (travel > threshold) away = false else if (travel < -threshold) away = !pinned()
        return Offset.Zero
    }
}

/** For the tabs to come back when another list is shown. */
val LocalBarRetreat = staticCompositionLocalOf<BarRetreat?> { null }
