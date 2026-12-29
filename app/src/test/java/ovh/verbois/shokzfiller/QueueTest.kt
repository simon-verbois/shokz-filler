package ovh.verbois.shokzfiller

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ovh.verbois.shokzfiller.core.Id3
import ovh.verbois.shokzfiller.core.Tags
import ovh.verbois.shokzfiller.device.DeviceCopier
import ovh.verbois.shokzfiller.device.DeviceFile
import ovh.verbois.shokzfiller.device.DeviceFolder
import ovh.verbois.shokzfiller.device.Entry
import ovh.verbois.shokzfiller.device.Journal
import ovh.verbois.shokzfiller.queue.Recipe
import ovh.verbois.shokzfiller.queue.Stage
import ovh.verbois.shokzfiller.queue.Transfer
import ovh.verbois.shokzfiller.queue.TransferHistory
import ovh.verbois.shokzfiller.queue.TransferQueue

/** A headset in memory that can run out of space or disconnect in the middle of a copy. */
class FakeFolder(override val key: String = "root") : DeviceFolder {
    val files = LinkedHashMap<String, ByteArray>()
    val folders = LinkedHashMap<String, FakeFolder>()
    /** Names in the order they were published. */
    val published = mutableListOf<String>()
    var free: Long? = null
    /** Disconnect once this many bytes of the next copy are written. */
    var failAfter: Int? = null

    override fun list() =
        files.map { Entry(it.key, it.value.size.toLong()) } + folders.keys.map { Entry(it, isFolder = true) }

    override fun freeBytes() = free

    override fun folder(name: String, create: Boolean): DeviceFolder? =
        folders[name] ?: if (create) FakeFolder("$key/$name").also { folders[name] = it } else null

    override fun create(name: String): DeviceFile {
        check(name !in files) { "Would overwrite $name" }
        files[name] = ByteArray(0)
        return FakeFile(name)
    }

    override fun file(name: String): DeviceFile? = if (name in files) FakeFile(name) else null

    override fun rename(name: String, to: String) = error("unused")

    override fun move(name: String, destination: DeviceFolder) = error("unused")

    override fun delete(name: String) {
        files.remove(name)
    }

    private inner class FakeFile(override var name: String) : DeviceFile {
        override val size: Long get() = files.getValue(name).size.toLong()

        override fun write(append: Boolean, block: (OutputStream) -> Unit) {
            val start = if (append) files.getValue(name) else ByteArray(0)
            val written = ByteArrayOutputStream().apply { write(start) }
            val output =
                object : OutputStream() {
                    override fun write(b: Int) = written.write(b)

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        val limit = failAfter
                        if (limit != null && written.size() + len > limit) {
                            written.write(b, off, limit - written.size())
                            failAfter = null
                            throw IOException("The headset was unplugged")
                        }
                        written.write(b, off, len)
                    }
                }
            try {
                block(output)
            } finally {
                files[name] = written.toByteArray()
            }
        }

        override fun read(): InputStream = ByteArrayInputStream(files.getValue(name))

        override fun rename(name: String): String {
            check(name !in files) { "Would overwrite $name" }
            files[name] = files.remove(this.name)!!
            published.add(name)
            this.name = name
            return name
        }

        override fun delete() {
            files.remove(name)
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class QueueTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun mp3(id: String, size: Int = 4000) = Id3.tag(Tags(id, "A", id)) + ByteArray(size) { it.toByte() }

    private fun copier() = DeviceCopier(Journal(File(temporary.root, "journal.json")))

    private fun TestScope.queue(device: FakeFolder?) =
        TransferQueue({ device }, temporary.newFolder(), this, copier(), StandardTestDispatcher(testScheduler))

    private fun transfer(id: String, position: Int? = null, gate: CompletableDeferred<Unit>? = null, fail: Boolean = false,
        onDownload: () -> Unit = {}) =
        Transfer(id, id, "A", "$id.mp3",
            object : Recipe {
                override suspend fun download(workDir: File, progress: (Float) -> Unit): File {
                    onDownload()
                    gate?.await()
                    if (fail) throw IOException("No network")
                    return File(workDir, "raw").apply { writeBytes(mp3(id)) }
                }

                override suspend fun convert(downloaded: File, workDir: File) = downloaded
            }, position)

    @Test
    fun publishesInOrderEvenWhenTheFirstIsSlow() = runTest {
        val device = FakeFolder()
        val queue = queue(device)
        val slow = CompletableDeferred<Unit>()
        queue.add(listOf(transfer("one", 1, slow), transfer("two", 2), transfer("three", 3)), "Mix")
        advanceUntilIdle()
        assertTrue(device.folders["Mix"]?.published.orEmpty().isEmpty())
        assertEquals(Stage.Waiting, queue.items.value[1].stage)
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("one.mp3", "two.mp3", "three.mp3"), device.folders["Mix"]!!.published)
    }

    @Test
    fun aFailedOrCancelledItemDoesNotBlockTheOthers() = runTest {
        val device = FakeFolder()
        val queue = queue(device)
        val never = CompletableDeferred<Unit>()
        queue.add(listOf(transfer("one", 1, fail = true), transfer("two", 2, never), transfer("three", 3)), null)
        queue.cancel(listOf(queue.items.value[1].id))
        advanceUntilIdle()
        assertEquals(listOf(Stage.Failed, Stage.Cancelled, Stage.Complete), queue.items.value.map { it.stage })
        assertEquals(4, queue.reserved(null))
    }

    @Test
    fun runsThreeDownloadsAtMost() = runTest {
        val gate = CompletableDeferred<Unit>()
        var started = 0
        val queue = queue(FakeFolder())
        queue.add((1..5).map { transfer("t$it", gate = gate) { started++ } }, null)
        advanceUntilIdle()
        assertEquals(3, started)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(5, started)
    }

    @Test
    fun skipsWhatTheHeadsetAlreadyHoldsBySourceAndNotByName() = runTest {
        val device = FakeFolder()
        device.files["renamed by the user.mp3"] = mp3("known")
        device.files["new.mp3"] = mp3("something else")
        var downloads = 0
        val queue = queue(device)
        queue.add(listOf(transfer("known") { downloads++ }, transfer("new") { downloads++ }), null)
        advanceUntilIdle()
        assertEquals(listOf(Stage.Skipped, Stage.Complete), queue.items.value.map { it.stage })
        assertEquals(1, downloads)
        assertTrue("new 2.mp3" in device.files)
    }

    @Test
    fun resumesAnInterruptedCopy() = runTest {
        val device = FakeFolder()
        val source = temporary.newFile().apply { writeBytes(mp3("x", 800_000)) }
        val copier = copier()
        device.failAfter = 300_000
        assertThrows(IOException::class.java) { copier.copy(source, device, "x.mp3") }
        val partial = device.files.keys.single()
        assertTrue(partial.endsWith(DeviceCopier.PARTIAL_SUFFIX))
        var first = 1f
        copier.copy(source, device, "x.mp3", { first = minOf(first, it) })
        assertTrue(first > 0.3f)
        assertEquals(setOf("x.mp3"), device.files.keys)
        assertArrayEquals(source.readBytes(), device.files.getValue("x.mp3"))
    }

    @Test
    fun leavesAForeignPartialAloneAndRefusesALackOfSpace() {
        val device = FakeFolder()
        val source = temporary.newFile().apply { writeBytes(mp3("x")) }
        val copier = copier()
        device.failAfter = 100
        assertThrows(IOException::class.java) { copier.copy(source, device, "x.mp3") }
        val partial = device.files.keys.single()
        device.files[partial] = ByteArray(100) { 7 }
        copier.copy(source, device, "x.mp3")
        assertArrayEquals(ByteArray(100) { 7 }, device.files.getValue(partial))
        device.free = 10
        assertThrows(IOException::class.java) { copier.copy(source, device, "y.mp3") }
        assertTrue("y.mp3" !in device.files)
    }

    @Test
    fun restoresFinishedTransfersAndClearingSurvivesReopening() = runTest {
        val device = FakeFolder()
        val path = File(temporary.root, "history.json")
        val dispatcher = StandardTestDispatcher(testScheduler)
        fun openQueue() = TransferQueue(
            { device }, temporary.newFolder(), backgroundScope, copier(), dispatcher, TransferHistory(path),
        )
        val original = openQueue()
        original.add(listOf(transfer("finished"), transfer("failed", fail = true)), "Mix")
        runCurrent()
        val reopened = openQueue()
        runCurrent()
        assertEquals(listOf(Stage.Complete, Stage.Failed), reopened.items.value.map { it.stage })
        assertEquals(listOf("finished.mp3", "No network"), reopened.items.value.map { it.message })
        assertEquals(listOf("Mix", "Mix"), reopened.items.value.map { it.folder })
        assertTrue(reopened.items.value.none { it.retryable })

        reopened.clearFinished()
        runCurrent()
        val cleared = openQueue()
        runCurrent()
        assertTrue(cleared.items.value.isEmpty())
        assertEquals(listOf("finished.mp3"), device.folders.getValue("Mix").published)
    }

    @Test
    fun unfinishedWorkIsListedAsInterruptedAndDoesNotRunAgain() = runTest {
        val device = FakeFolder()
        val path = File(temporary.root, "history.json")
        val dispatcher = StandardTestDispatcher(testScheduler)
        fun openQueue() = TransferQueue(
            { device }, temporary.newFolder(), backgroundScope, copier(), dispatcher, TransferHistory(path),
        )
        val original = openQueue()
        val pending = CompletableDeferred<Unit>()
        original.add(listOf(transfer("pending", gate = pending)), null)
        runCurrent()
        assertEquals(Stage.Downloading, original.items.value.single().stage)
        val reopened = openQueue()
        runCurrent()
        assertEquals(Stage.Interrupted, reopened.items.value.single().stage)
        assertTrue(device.published.isEmpty())

        pending.complete(Unit)
        runCurrent()
    }

    @Test
    fun retriesAFailedItem() = runTest {
        val device = FakeFolder()
        val queue = queue(device)
        var fail = true
        queue.add(listOf(transfer("one", 1) { if (fail) throw IOException("No network") }), null)
        advanceUntilIdle()
        assertEquals(Stage.Failed, queue.items.value.single().stage)
        fail = false
        queue.retry(listOf(queue.items.value.single().id))
        advanceUntilIdle()
        assertEquals(Stage.Complete, queue.items.value.single().stage)
        queue.clearFinished()
        assertTrue(queue.items.value.isEmpty())
    }
}
