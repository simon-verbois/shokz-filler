package ovh.verbois.shokzfiller.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.core.Naming
import ovh.verbois.shokzfiller.device.Entry
import ovh.verbois.shokzfiller.device.SafFolder
import ovh.verbois.shokzfiller.device.SystemEntries
import ovh.verbois.shokzfiller.device.path
import ovh.verbois.shokzfiller.player.Playable
import ovh.verbois.shokzfiller.player.Source

data class DeviceState(
    val title: String = "",
    val removable: Boolean = false,
    val free: Long? = null,
    val total: Long? = null,
    val available: Boolean = false,
)

/** The files of the headset. Every change is made off the UI thread and only on request. */
class Files(private val app: ShokzApp) {
    var device by mutableStateOf<DeviceState?>(null)
        private set
    var path by mutableStateOf<String?>(null)
        private set
    var entries by mutableStateOf(Listing<Entry>())
        private set
    val selection = mutableStateListOf<String>()
    var message by mutableStateOf("")
    var interrupted by mutableStateOf(0)
        private set
    var busy by mutableStateOf(false)
        private set

    private fun current(): SafFolder =
        app.folder()?.let { it.path(path, create = false) as SafFolder? }
            ?: throw IOException(app.getString(R.string.the_headset_is_not_connected))

    fun home() {
        path = null
        selection.clear()
        refresh()
    }

    fun open(name: String) {
        path = path?.let { "$it/$name" } ?: name
        selection.clear()
        entries = Listing(loading = true)
        refresh()
    }

    fun up(): Boolean {
        val current = path ?: return false
        path = current.substringBeforeLast('/', "").ifEmpty { null }
        selection.clear()
        refresh()
        return true
    }

    fun refresh() {
        app.scope.launch {
            val root = app.folder()
            if (root == null) {
                device = null
                entries = Listing()
                return@launch
            }
            val description = withContext(Dispatchers.IO) { runCatching { root.describe() }.getOrNull() }
            device =
                description?.let { DeviceState(it.title, it.removable, it.free, it.total, true) }
                    ?: DeviceState(title = app.getString(R.string.headset_not_connected))
            if (description == null) {
                path = null
                entries = Listing(error = app.getString(R.string.plug_the_headset_in_or_choose_its))
                return@launch
            }
            entries = Listing(entries.items, loading = true)
            entries =
                try {
                    withContext(Dispatchers.IO) {
                        interrupted = app.journal.all().size
                        Listing(
                            current().list()
                                .filter { !SystemEntries.isSystem(it.name) && (it.isFolder || it.name.endsWith(".mp3", true)) }
                                .sortedWith(compareBy<Entry>({ !it.isFolder }, { it.name.lowercase() })))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    path = null
                    Listing(error = e.message ?: app.getString(R.string.the_headset_is_not_available))
                }
            selection.retainAll(entries.items.orEmpty().map { it.name }.toSet())
        }
    }

    private fun change(action: () -> Unit) {
        if (busy) return
        busy = true
        app.scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                selection.clear()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: app.getString(R.string.the_operation_failed)
            } finally {
                busy = false
                refresh()
            }
        }
    }

    /** Folders are only created at the root, as on the desktop. */
    fun newFolder(name: String) = change {
        val root = app.folder() ?: throw IOException(app.getString(R.string.the_headset_is_not_connected))
        val clean = Naming.sanitize(name)
        if (root.names().any { it.equals(clean, ignoreCase = true) }) throw IOException("$clean already exists")
        root.folder(clean, create = true)
    }

    fun rename(entry: Entry, name: String) = change {
        val suffix = if (entry.isFolder) "" else ".mp3"
        val stem = if (name.endsWith(".mp3", true) && !entry.isFolder) name.dropLast(4) else name
        current().rename(entry.name, Naming.sanitize(stem, 220) + suffix)
    }

    /** Moves the chosen entries to [destination] (null: the root). */
    fun move(names: List<String>, destination: String?) = change {
        val source = current()
        val root = app.folder() ?: throw IOException(app.getString(R.string.the_headset_is_not_connected))
        val target = root.path(destination, create = false) ?: throw IOException(app.getString(R.string.the_destination_is_gone))
        val folders = source.list().filter { it.isFolder }.map { it.name }.toSet()
        if (destination != null && names.any { it in folders }) {
            throw IOException(app.getString(R.string.a_folder_cannot_be_placed_inside_another))
        }
        names.forEach { source.move(it, target) }
    }

    fun delete(names: List<String>) = change {
        val folder = current()
        names.forEach(folder::delete)
    }

    fun resume() {
        app.scope.launch {
            message =
                try {
                    val count = app.resumeCopies()
                    if (count == 0) app.getString(R.string.nothing_can_be_resumed) else app.getString(R.string.resuming_copies, count)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.message ?: app.getString(R.string.could_not_resume)
                }
            interrupted = 0
        }
    }

    fun playable(name: String): Playable {
        val folder = path
        return Playable("file:${folder.orEmpty()}/$name", name.removeSuffix(".mp3")) {
            withContext(Dispatchers.IO) {
                val target = app.folder()?.path(folder, create = false) as SafFolder?
                Source.Content((target ?: error(app.getString(R.string.the_headset_is_not_connected))).uri(name))
            }
        }
    }
}
