package ovh.verbois.shokzfiller

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ovh.verbois.shokzfiller.data.Cover
import ovh.verbois.shokzfiller.data.CoverStore

class CoversTest {
    private val folder: File = Files.createTempDirectory("covers").toFile()

    @Test
    fun coverIsFetchedOnceThenReadFromDisk() = runBlocking {
        var calls = 0
        val store = CoverStore(folder) { calls++; byteArrayOf(1, 2) }
        val cover = Cover("song:a", "https://example.invalid/a")
        assertArrayEquals(byteArrayOf(1, 2), store.load(cover))
        assertArrayEquals(byteArrayOf(1, 2), store.load(cover))
        assertEquals(1, calls)
    }

    @Test
    fun failureGivesNothingAndKeepsNothing() = runBlocking {
        val store = CoverStore(folder) { throw IOException("offline") }
        assertNull(store.load(Cover("song:a", "https://example.invalid/a")))
        assertEquals(0, folder.listFiles()?.size ?: 0)
    }

    @Test
    fun cacheStaysBoundedAndCanBeCleared() = runBlocking {
        val store = CoverStore(folder, limit = 4) { byteArrayOf(1) }
        repeat(10) { store.load(Cover("song:$it", "https://example.invalid/$it")) }
        assert(folder.listFiles()!!.size <= 4)
        store.clear()
        assertEquals(0, folder.listFiles()!!.size)
    }
}
