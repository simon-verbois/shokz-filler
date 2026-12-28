package ovh.verbois.shokzfiller.device

import java.io.InputStream
import java.io.OutputStream

data class Entry(val name: String, val size: Long = 0, val isFolder: Boolean = false, val modified: Long = 0)

/** A folder on the headset. Kept small so that tests can fake a disconnect or a full disk. */
interface DeviceFolder {
    /** Stable identity of this folder, used to order and resume copies. */
    val key: String

    fun list(): List<Entry>

    fun names(): List<String> = list().map { it.name }

    /** The sub-folder [name], created when [create] is set; null when it does not exist. */
    fun folder(name: String, create: Boolean): DeviceFolder?

    fun create(name: String): DeviceFile

    /** The existing file [name], or null. */
    fun file(name: String): DeviceFile?

    /** Renames an entry without replacing anything. */
    fun rename(name: String, to: String)

    /** Moves an entry into [destination] and returns the name it has there. */
    fun move(name: String, destination: DeviceFolder): String

    /** Deletes a file, or a folder with its content. Only on an explicit user request. */
    fun delete(name: String)

    /** Free bytes on the volume, or null when unknown. */
    fun freeBytes(): Long? = null
}

interface DeviceFile {
    val name: String
    val size: Long

    /** Writes and flushes to the device before returning; [append] continues a partial copy. */
    fun write(append: Boolean, block: (OutputStream) -> Unit)

    fun read(): InputStream

    /** Renames without replacing anything and returns the name actually given. */
    fun rename(name: String): String

    fun delete()
}

/** Operating system clutter that is never shown nor touched (desktop `files.py`). */
object SystemEntries {
    private val names =
        setOf("system", "system volume information", "\$recycle.bin", "recycler", "lost+found", "lost.dir", "android")
    private val recovered = Regex("found\\.\\d{3}")

    fun isSystem(name: String): Boolean {
        val key = name.lowercase()
        return key.startsWith(".") || key in names || recovered.matches(key)
    }
}

/** The folder at [path] ("A/B") below this one; null when missing and not [create]d. */
fun DeviceFolder.path(path: String?, create: Boolean): DeviceFolder? =
    path.orEmpty().split('/').filter { it.isNotEmpty() }.fold(this as DeviceFolder?) { folder, name ->
        require(name != "." && name != "..") { "Invalid folder" }
        folder?.folder(name, create)
    }
