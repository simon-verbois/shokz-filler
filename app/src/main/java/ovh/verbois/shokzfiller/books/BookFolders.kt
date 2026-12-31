package ovh.verbois.shokzfiller.books

import java.util.Locale
import ovh.verbois.shokzfiller.core.Audiobook
import ovh.verbois.shokzfiller.core.Id3
import ovh.verbois.shokzfiller.core.Naming
import ovh.verbois.shokzfiller.device.DeviceFolder

/**
 * The folder of each book. Two books may have the same name, or names that only differ past the
 * length limit: they never share a folder, whether it is on the headset already or only queued.
 */
class BookFolders {
    /** Folders handed out, which may not exist on the headset yet. FAT names are case-insensitive. */
    private val claimed = HashMap<String, String>()

    @Synchronized
    fun choose(root: DeviceFolder, book: Audiobook): String {
        val names = root.names().mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        var candidate = book.folderName
        var number = 2
        while (true) {
            val key = candidate.lowercase(Locale.ROOT)
            val owner = claimed[key]
            if (owner == book.id || owner == null && (key !in names || holds(root, candidate, book))) break
            candidate = Naming.sanitize("${book.folderName} ${number++}", 90)
        }
        claimed[candidate.lowercase(Locale.ROOT)] = book.id
        return candidate
    }

    /** Whether the folder [name] is free for [book]: empty of MP3s, or already holding it. */
    private fun holds(root: DeviceFolder, name: String, book: Audiobook): Boolean {
        val folder = root.folder(name, create = false) ?: return false
        val first =
            folder.list().filter { !it.isFolder && it.name.endsWith(".mp3", true) }.minByOrNull { it.name }
                ?: return true
        val source = folder.file(first.name)?.read()?.use(Id3::sourceId)
        return source.orEmpty().startsWith("audiobook:${book.id}:")
    }
}
