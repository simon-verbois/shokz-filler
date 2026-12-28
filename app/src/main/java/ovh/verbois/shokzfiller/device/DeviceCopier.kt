package ovh.verbois.shokzfiller.device

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import org.json.JSONObject
import ovh.verbois.shokzfiller.core.Id3
import ovh.verbois.shokzfiller.core.Naming

/** An interrupted copy, kept so that the user can resume it. */
data class Partial(
    val folder: String,
    val name: String,
    val partial: String,
    val source: String,
    val size: Long,
    val sha256: String,
)

/** The interrupted copies, in a JSON file. */
class Journal(private val file: File) {
    @Synchronized
    fun all(): List<Partial> =
        runCatching {
            val data = JSONObject(file.readText())
            data.keys().asSequence().map { key ->
                val v = data.getJSONObject(key)
                Partial(v.getString("folder"), v.getString("name"), v.getString("partial"),
                    v.getString("source"), v.getLong("size"), v.getString("sha256"))
            }.toList()
        }.getOrDefault(emptyList())

    fun find(folder: String, source: File): Partial? =
        all().firstOrNull { it.folder == folder && it.source == source.path }

    @Synchronized
    fun put(entry: Partial) = save(all().filter { it.partial != entry.partial } + entry)

    @Synchronized
    fun remove(partial: String) = save(all().filter { it.partial != partial })

    private fun save(entries: List<Partial>) {
        val data = JSONObject()
        entries.forEach {
            data.put(it.partial, JSONObject().put("folder", it.folder).put("name", it.name)
                .put("partial", it.partial).put("source", it.source).put("size", it.size).put("sha256", it.sha256))
        }
        file.parentFile?.mkdirs()
        val temporary = File(file.path + ".tmp")
        temporary.writeText(data.toString())
        check(temporary.renameTo(file)) { "Could not save the transfer journal" }
    }
}

/**
 * Copies through a unique partial file, verifies it, and only then renames it. Nothing already on
 * the device is ever overwritten or deleted. An interrupted copy is kept and resumed when the same
 * source is copied again. Calls must be serialized by the caller.
 */
class DeviceCopier(
    private val journal: Journal,
    private val partialId: () -> String = { UUID.randomUUID().toString().take(8) },
) {
    private val identities = HashMap<String, String>()

    /** True when an MP3 of [folder] carries [sourceId]. Names and titles are deliberately ignored. */
    fun contains(folder: DeviceFolder, sourceId: String): Boolean =
        folder.list().any { entry ->
            !entry.isFolder && entry.name.endsWith(".mp3", ignoreCase = true) &&
                identity(folder, entry) == sourceId
        }

    private fun identity(folder: DeviceFolder, entry: Entry): String {
        val key = "${folder.key}/${entry.name}/${entry.size}/${entry.modified}"
        return synchronized(identities) { identities[key] }
            ?: (folder.file(entry.name)?.read()?.use(Id3::sourceId) ?: "").also {
                synchronized(identities) { identities[key] = it }
            }
    }

    /** Copies [source] as [name] and returns the name given, which differs only on a collision. */
    fun copy(
        source: File,
        folder: DeviceFolder,
        name: String,
        progress: (Float) -> Unit = {},
        checkCancelled: () -> Unit = {},
    ): String {
        val size = source.length()
        if (size >= MAX_FILE) throw IOException("The file is larger than the 4 GiB a headset can store")
        val expected = source.inputStream().use { digest(it, checkCancelled) }
        var entry = journal.find(folder.key, source)
        var file = entry?.let { folder.file(it.partial) }
        if (entry != null && file != null && (entry.sha256 != expected || entry.size != size || !matches(file, source, checkCancelled))) {
            // Not a prefix of this source: left alone for the user to inspect.
            file = null
        }
        if (entry != null && file == null) journal.remove(entry.partial)
        val offset = file?.size ?: 0L
        val free = folder.freeBytes()
        if (free != null && free < size - offset) throw IOException("The headset does not have enough free space")
        if (file == null) {
            val partial = "$name.${partialId()}$PARTIAL_SUFFIX"
            file = folder.create(partial)
            entry = Partial(folder.key, name, file.name, source.path, size, expected)
            journal.put(entry)
        }
        var written = offset
        file.write(append = offset > 0) { output ->
            source.inputStream().use { input ->
                skip(input, offset)
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    checkCancelled()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    written += count
                    if (size > 0) progress(written.toFloat() / size)
                }
            }
        }
        if (file.read().use { digest(it, checkCancelled) } != expected) {
            throw IOException("The copy could not be verified")
        }
        val partial = file.name
        val final = file.rename(Naming.freeName(name, folder.names()))
        journal.remove(partial)
        return final
    }

    /** True when the partial [file] is a prefix of [source]. */
    private fun matches(file: DeviceFile, source: File, checkCancelled: () -> Unit): Boolean {
        val length = file.size
        if (length > source.length()) return false
        val written = file.read().use { digest(it, checkCancelled) }
        val prefix = source.inputStream().use { digest(it, checkCancelled, length) }
        return written == prefix
    }

    private fun skip(input: InputStream, count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped <= 0) throw IOException("The source changed while resuming")
            remaining -= skipped
        }
    }

    private fun digest(input: InputStream, checkCancelled: () -> Unit, limit: Long = Long.MAX_VALUE): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        var remaining = limit
        while (remaining > 0) {
            checkCancelled()
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) break
            digest.update(buffer, 0, count)
            remaining -= count
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    companion object {
        const val PARTIAL_SUFFIX = ".shokz-filler.part"
        const val MAX_FILE = 4L * 1024 * 1024 * 1024 - 1
    }
}
