package ovh.verbois.shokzfiller

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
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
    fun concurrentLoadsOfTheSameCoverShareOneDownload() = runBlocking {
        val calls = AtomicInteger()
        val store = CoverStore(folder) {
            calls.incrementAndGet()
            byteArrayOf(1, 2)
        }
        val cover = Cover("song:a", "https://example.invalid/a")
        val first = async { store.load(cover) }
        val second = async { store.load(cover) }
        assertArrayEquals(byteArrayOf(1, 2), first.await())
        assertArrayEquals(byteArrayOf(1, 2), second.await())
        assertEquals(1, calls.get())
    }

    @Test
    fun anInFlightDownloadCannotRefillAClearedCache() = runBlocking {
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val store = CoverStore(folder) {
            started.countDown()
            check(finish.await(5, TimeUnit.SECONDS))
            byteArrayOf(1)
        }
        val loading = async { store.load(Cover("song:a", "https://example.invalid/a")) }
        withContext(Dispatchers.IO) {
            check(started.await(5, TimeUnit.SECONDS))
            store.clear()
            finish.countDown()
        }
        loading.await()
        assertEquals(0, folder.listFiles()?.size ?: 0)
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
