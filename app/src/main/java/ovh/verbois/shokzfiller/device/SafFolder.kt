package ovh.verbois.shokzfiller.device

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.system.Os
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** A folder picked through the Storage Access Framework. */
class SafFolder(
    private val context: Context,
    private val tree: Uri,
    private val folderId: String = DocumentsContract.getTreeDocumentId(tree),
) : DeviceFolder {
    private val resolver get() = context.contentResolver
    private val rootId get() = DocumentsContract.getTreeDocumentId(tree)
    private val self get() = document(folderId)

    override val key: String get() = folderId

    private fun document(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    data class Description(val title: String, val removable: Boolean, val free: Long?, val total: Long?)

    /** Volume label and space, or null when the volume is not mounted or access was lost. */
    fun describe(): Description? {
        if (runCatching { children() }.isFailure) return null
        val volumeId = rootId.substringBefore(':')
        val manager = context.getSystemService(StorageManager::class.java)
        val volume =
            manager.storageVolumes.firstOrNull {
                if (volumeId == "primary") it.isPrimary else it.uuid == volumeId
            }
        val path = rootId.substringAfter(':')
        val label = volume?.getDescription(context) ?: volumeId
        val space = space()
        return Description(
            title = if (path.isEmpty()) label else "$label / $path",
            removable = volume?.isRemovable == true && volumeId != "primary",
            free = space?.first,
            total = space?.second,
        )
    }

    /** Free and total bytes, read through any file or the folder itself. */
    private fun space(): Pair<Long, Long>? {
        val file = runCatching { children().firstOrNull { !it.entry.isFolder } }.getOrNull()
        val targets = listOfNotNull(file?.let { document(it.id) }, self)
        return targets.firstNotNullOfOrNull { uri ->
            runCatching {
                resolver.openFileDescriptor(uri, "r")!!.use {
                    val stat = Os.fstatvfs(it.fileDescriptor)
                    stat.f_bavail * stat.f_frsize to stat.f_blocks * stat.f_frsize
                }
            }.getOrNull()
        }
    }

    override fun freeBytes(): Long? = space()?.first

    private data class Child(val id: String, val entry: Entry)

    private fun children(): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId)
        val columns =
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_SIZE,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_LAST_MODIFIED,
            )
        val cursor =
            resolver.query(uri, columns, null, null, null)
                ?: throw IOException("The headset folder is not available")
        return cursor.use {
            generateSequence {
                    if (!it.moveToNext()) null
                    else
                        Child(
                            it.getString(0),
                            Entry(it.getString(1), it.getLong(2), it.getString(3) == Document.MIME_TYPE_DIR, it.getLong(4)),
                        )
                }
                .toList()
        }
    }

    private fun child(name: String) =
        children().let { all ->
            all.firstOrNull { it.entry.name == name } ?: all.firstOrNull { it.entry.name.equals(name, ignoreCase = true) }
        }

    private fun required(name: String) = child(name) ?: throw IOException("$name is no longer on the headset")

    /** Content address of a file, to play it. */
    fun uri(name: String): Uri = document(required(name).id)

    override fun list(): List<Entry> = children().map { it.entry }

    override fun folder(name: String, create: Boolean): SafFolder? {
        val existing = child(name)
        if (existing != null) {
            if (!existing.entry.isFolder) throw IOException("A file named $name is in the way")
            return SafFolder(context, tree, existing.id)
        }
        if (!create) return null
        val uri =
            DocumentsContract.createDocument(resolver, self, Document.MIME_TYPE_DIR, name)
                ?: throw IOException("Could not create the folder $name")
        return SafFolder(context, tree, DocumentsContract.getDocumentId(uri))
    }

    override fun create(name: String): DeviceFile {
        val uri =
            DocumentsContract.createDocument(resolver, self, "application/octet-stream", name)
                ?: throw IOException("Could not write to the headset (disconnected or read-only?)")
        return SafFile(uri, name)
    }

    override fun file(name: String): DeviceFile? =
        child(name)?.takeUnless { it.entry.isFolder }?.let { SafFile(document(it.id), it.entry.name) }

    override fun rename(name: String, to: String) {
        if (to != name && child(to)?.takeUnless { it.entry.name == name } != null) {
            throw IOException("$to already exists")
        }
        DocumentsContract.renameDocument(resolver, document(required(name).id), to)
            ?: throw IOException("Could not rename $name")
    }

    override fun move(name: String, destination: DeviceFolder): String {
        val target = destination as SafFolder
        val source = required(name)
        if (target.folderId == folderId) return name
        if (target.child(name) != null) throw IOException("$name already exists there")
        DocumentsContract.moveDocument(resolver, document(source.id), self, target.self)
            ?: throw IOException("Could not move $name")
        return name
    }

    override fun delete(name: String) {
        val found = child(name) ?: return
        if (!DocumentsContract.deleteDocument(resolver, document(found.id))) {
            throw IOException("Could not delete $name")
        }
    }

    private inner class SafFile(private var uri: Uri, override var name: String) : DeviceFile {
        override val size: Long
            get() =
                resolver.query(uri, arrayOf(Document.COLUMN_SIZE), null, null, null)?.use {
                    if (it.moveToFirst()) it.getLong(0) else null
                } ?: throw IOException("Could not read $name")

        override fun write(append: Boolean, block: (OutputStream) -> Unit) {
            val descriptor =
                resolver.openFileDescriptor(uri, if (append) "wa" else "w")
                    ?: throw IOException("Could not open $name")
            descriptor.use {
                FileOutputStream(it.fileDescriptor).use { output ->
                    try {
                        block(output)
                    } finally {
                        // Also what is left of an interrupted copy, so that it can be resumed.
                        runCatching { output.fd.sync() }
                    }
                    output.fd.sync()
                }
            }
        }

        override fun read(): InputStream =
            resolver.openInputStream(uri) ?: throw IOException("Could not read back $name")

        override fun rename(name: String): String {
            uri =
                DocumentsContract.renameDocument(resolver, uri, name)
                    ?: throw IOException("Could not rename the copy")
            val columns = arrayOf(Document.COLUMN_DISPLAY_NAME)
            this.name =
                resolver.query(uri, columns, null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: name
            return this.name
        }

        override fun delete() {
            DocumentsContract.deleteDocument(resolver, uri)
        }
    }
}
