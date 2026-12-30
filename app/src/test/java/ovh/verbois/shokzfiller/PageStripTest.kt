package ovh.verbois.shokzfiller

import org.junit.Assert.assertEquals
import org.junit.Test
import ovh.verbois.shokzfiller.ui.PageStrip

class PageStripTest {
    private fun PageStrip.now() = places.toMap()

    @Test
    fun `a page comes from the side it has in the bar, right next to the current one`() {
        val strip = PageStrip(0)
        strip.show(3)
        assertEquals(mapOf(0 to 0, 3 to 1), strip.now())
        strip.settle()
        strip.show(1)
        assertEquals(mapOf(3 to 1, 1 to 0), strip.now())
        strip.settle()
        assertEquals(mapOf(1 to 0), strip.now())
    }

    @Test
    fun `going back halfway keeps both pages where they are`() {
        val strip = PageStrip(1)
        strip.show(2)
        strip.show(1)
        assertEquals(mapOf(1 to 0, 2 to 1), strip.now())
        assertEquals(1, strip.current)
    }

    @Test
    fun `a third page never overlaps those still leaving`() {
        val strip = PageStrip(0)
        strip.show(1)
        strip.show(2)
        assertEquals(mapOf(0 to 0, 1 to 1, 2 to 2), strip.now())
    }

    @Test
    fun `a page still leaving on that side is passed over`() {
        val strip = PageStrip(1)
        strip.show(0)
        strip.show(2)
        assertEquals(mapOf(1 to 0, 0 to -1, 2 to 1), strip.now())
    }

    @Test
    fun `without sliding only the new page is drawn`() {
        val strip = PageStrip(0)
        strip.show(2, slide = false)
        assertEquals(mapOf(2 to 0), strip.now())
    }
}
