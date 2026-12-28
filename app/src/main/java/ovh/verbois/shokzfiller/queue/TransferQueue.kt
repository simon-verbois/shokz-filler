package ovh.verbois.shokzfiller.queue

import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import ovh.verbois.shokzfiller.core.OrderGate
import ovh.verbois.shokzfiller.device.DeviceCopier
import ovh.verbois.shokzfiller.device.DeviceFolder
import ovh.verbois.shokzfiller.device.path

/** How one MP3 is made: fetched, then converted and tagged. */
interface Recipe {
    suspend fun download(workDir: File, progress: (Float) -> Unit): File

    /** Returns the finished, validated MP3 inside [workDir]. */
    suspend fun convert(downloaded: File, workDir: File): File
}

/** One MP3 to put on the headset. */
class Transfer(
    /** Identity recorded in the file: a video, a file or a book chapter. */
    val sourceId: String,
    val title: String,
    val subtitle: String,
    val fileName: String,
    val recipe: Recipe,
    /** Position in the destination's playback order, or null when order does not matter. */
    val position: Int? = null,
)

enum class Stage(val active: Boolean) {
    Queued(true),
    Downloading(true),
    Converting(true),
    Waiting(true),
    Transferring(true),
    Complete(false),
    Skipped(false),
    Failed(false),
    Cancelled(false),
}

data class Item(
    val id: String,
    val title: String,
    val subtitle: String,
    val folder: String?,
    val stage: Stage = Stage.Queued,
    val progress: Float = 0f,
    val message: String = "",
)

/**
 * The desktop pipeline: 3 downloads, 2 conversions, 1 copy at a time, and numbered files published
 * strictly in order. Nothing already on the headset is downloaded or copied again.
 */
class TransferQueue(
    private val root: () -> DeviceFolder?,
    private val cache: File,
    private val scope: CoroutineScope,
    private val copier: DeviceCopier,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private class Entry(
        val order: Transfer,
        val folder: String?,
        val gate: OrderGate?,
        val workDir: File,
    ) {
        var made: File? = null
        var job: Job? = null
    }

    private val downloads = Semaphore(MAX_DOWNLOADS)
    private val conversions = Semaphore(MAX_CONVERSIONS)
    private val copying = Mutex()
    private val entries = ConcurrentHashMap<String, Entry>()
    private val gates = HashMap<String?, Pair<OrderGate, Int>>()
    private val state = MutableStateFlow<List<Item>>(emptyList())
    val items = state.asStateFlow()

    /** The position after the last one handed out for [folder] by this queue, or 1. */
    @Synchronized
    fun reserved(folder: String?): Int = gates[folder]?.second ?: 1

    /** Queues [orders] into [folder] (a path below the chosen root, null for the root), keeping their order. */
    @Synchronized
    fun add(orders: List<Transfer>, folder: String?) {
        val positions = orders.mapNotNull { it.position }
        var gate: OrderGate? = null
        if (positions.isNotEmpty()) {
            val first = positions.min()
            val previous = gates[folder]
            gate = previous?.first ?: OrderGate(first)
            // Positions between the last batch and this one belong to files already there.
            for (unused in (previous?.second ?: first) until first) gate.done(unused)
            gates[folder] = gate to maxOf(positions.max() + 1, previous?.second ?: 0)
        }
        for (order in orders) {
            val id = UUID.randomUUID().toString()
            val duplicate =
                state.value.any { item ->
                    item.stage.active && item.folder == folder && entries[item.id]?.order?.sourceId == order.sourceId
                }
            val entry = Entry(order, folder, gate, File(cache, id))
            entries[id] = entry
            val item = Item(id, order.title, order.subtitle, folder)
            state.update { it + item }
            if (duplicate) {
                update(id) { it.copy(stage = Stage.Skipped, message = "Already queued for this folder") }
                order.position?.let { gate?.done(it) }
            } else {
                start(id, entry)
            }
        }
    }

    private fun start(id: String, entry: Entry) {
        val previous = entry.job
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                previous?.join()
                run(id, entry)
            }
        entry.job = job
        // Also runs when the job is cancelled before it ever started.
        job.invokeOnCompletion {
            entry.order.position?.let { entry.gate?.done(it) }
            if (job.isCancelled) update(id) { it.copy(stage = Stage.Cancelled, progress = 0f, message = "") }
        }
        job.start()
    }

    fun cancel(ids: Collection<String>) {
        ids.forEach { entries[it]?.job?.cancel() }
    }

    /** Failed and cancelled items start again; a finished download or partial copy is reused. */
    fun retry(ids: Collection<String>) {
        for (item in state.value.filter { it.id in ids }) {
            if (item.stage != Stage.Failed && item.stage != Stage.Cancelled) continue
            val entry = entries[item.id] ?: continue
            update(item.id) { it.copy(stage = Stage.Queued, progress = 0f, message = "") }
            start(item.id, entry)
        }
    }

    fun clearFinished() {
        val finished = state.value.filter { !it.stage.active }.map { it.id }.toSet()
        finished.forEach { entries.remove(it) }
        state.update { list -> list.filter { it.id !in finished } }
    }

    private suspend fun run(id: String, entry: Entry) {
        val order = entry.order
        fun stage(stage: Stage, progress: Float, message: String = "") =
            update(id) { it.copy(stage = stage, progress = progress, message = message) }
        var finished = false
        try {
            if (root() == null) return stage(Stage.Failed, 0f, "Choose the headset folder first")
            if (onDevice(entry)) {
                finished = true
                return stage(Stage.Skipped, 1f, "Already on the headset")
            }
            var made = entry.made?.takeIf { it.isFile }
            if (made == null) {
                val downloaded =
                    downloads.withPermit {
                        stage(Stage.Downloading, 0f)
                        withContext(io) { entry.workDir.mkdirs() }
                        order.recipe.download(entry.workDir) { stage(Stage.Downloading, it * 0.5f) }
                    }
                made =
                    conversions.withPermit {
                        stage(Stage.Converting, 0.5f)
                        order.recipe.convert(downloaded, entry.workDir)
                    }
                entry.made = made
            }
            stage(Stage.Waiting, 0.75f)
            order.position?.let { entry.gate?.await(it) }
            copying.withLock {
                stage(Stage.Transferring, 0.75f)
                withContext(io) {
                    val device = root() ?: error("The headset is not connected")
                    val target = device.path(entry.folder, create = true)!!
                    if (copier.contains(target, order.sourceId)) {
                        stage(Stage.Skipped, 1f, "Already on the headset")
                    } else {
                        val name =
                            copier.copy(made, target, order.fileName,
                                { stage(Stage.Transferring, 0.75f + it * 0.25f) }) { coroutineContext.ensureActive() }
                        stage(Stage.Complete, 1f, name)
                    }
                }
            }
            finished = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = e.message?.trim()?.lineSequence()?.lastOrNull() ?: e.javaClass.simpleName
            stage(Stage.Failed, 0f, message)
        } finally {
            if (finished) entry.workDir.deleteRecursively()
        }
    }

    private suspend fun onDevice(entry: Entry): Boolean =
        withContext(io) {
            val device = root()
            val target = device?.path(entry.folder, create = false)
            target != null && copier.contains(target, entry.order.sourceId)
        }

    private fun update(id: String, change: (Item) -> Item) {
        state.update { list -> list.map { if (it.id == id) change(it) else it } }
    }

    companion object {
        const val MAX_DOWNLOADS = 3
        const val MAX_CONVERSIONS = 2
    }
}
