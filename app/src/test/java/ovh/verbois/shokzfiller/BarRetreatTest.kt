package ovh.verbois.shokzfiller

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ovh.verbois.shokzfiller.ui.BarRetreat

class BarRetreatTest {
    private fun BarRetreat.scroll(consumed: Float, available: Float = 0f, x: Float = 0f) =
        onPostScroll(Offset(x, consumed), Offset(0f, available), NestedScrollSource.UserInput)

    @Test
    fun `hides on the way down and returns on the way up`() {
        val bar = BarRetreat(threshold = 50f)
        bar.scroll(-30f)
        assertFalse(bar.away)
        bar.scroll(-30f)
        assertTrue(bar.away)
        // A tremor is not a change of direction.
        bar.scroll(20f)
        bar.scroll(-20f)
        assertTrue(bar.away)
        bar.scroll(40f)
        bar.scroll(40f)
        assertFalse(bar.away)
    }

    @Test
    fun `comes back where nothing scrolls and never leaves for a sideways or blocked scroll`() {
        val bar = BarRetreat(threshold = 50f)
        bar.scroll(0f, available = -200f)
        bar.scroll(0f, x = -300f)
        assertFalse(bar.away)
        bar.scroll(-60f)
        assertTrue(bar.away)
        bar.scroll(0f, available = 60f)
        assertFalse(bar.away)
        bar.scroll(-60f)
        bar.show()
        assertFalse(bar.away)
        bar.scroll(-30f)
        assertFalse(bar.away)
    }

    @Test
    fun `stays for screen readers`() {
        val bar = BarRetreat(threshold = 50f, pinned = { true })
        bar.scroll(-500f)
        assertFalse(bar.away)
    }
}
