package ovh.verbois.shokzfiller

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ovh.verbois.shokzfiller.player.PlayerState
import ovh.verbois.shokzfiller.player.needsUpdate

class PlayerSessionTest {
    private val playing = PlayerState("song:a", "Title", "Artist", true, playing = true, position = 10_000, duration = 60_000)

    @Test
    fun `elapsed time alone is left to Android`() {
        assertFalse(needsUpdate(playing, playing.copy(position = 15_200), 5_000))
        assertFalse(needsUpdate(playing.copy(playing = false), playing.copy(playing = false), 50_000))
    }

    @Test
    fun `jumps and state changes are sent`() {
        assertTrue(needsUpdate(playing, playing.copy(position = 40_000), 1_000))
        assertTrue(needsUpdate(playing, playing.copy(position = 11_000, playing = false), 1_000))
        assertTrue(needsUpdate(playing, playing.copy(id = "song:b"), 0))
        assertTrue(needsUpdate(playing.copy(loading = 0.5f, playing = false), playing, 0))
        // Restarted after the end, or stalled while the network catches up.
        assertTrue(needsUpdate(playing.copy(position = 60_000), playing.copy(position = 300), 300))
        assertTrue(needsUpdate(playing, playing, 4_000))
    }
}
