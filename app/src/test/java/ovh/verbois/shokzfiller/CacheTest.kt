package ovh.verbois.shokzfiller

import java.io.File
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ovh.verbois.shokzfiller.data.PlaylistCache
import ovh.verbois.shokzfiller.data.SongCache

class CacheTest {
    @get:Rule val folder = TemporaryFolder()

    private fun file(text: String): File = folder.newFile().apply { writeText(text) }

    @Test
    fun damagedCachesAreEmptyOnes() {
        // Valid JSON, but not what was written: an older or a cut file.
        val playlists = PlaylistCache(file("""{"playlists":[{"title":"no id"}],"tracks":{"p":[{}]}}"""))
        assertNull(playlists.playlists())
        assertNull(playlists.tracks("p"))
        assertNull(SongCache(file("""{"v":[1]}""")).get("v"))
    }
}
