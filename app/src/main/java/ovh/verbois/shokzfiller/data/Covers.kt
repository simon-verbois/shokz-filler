package ovh.verbois.shokzfiller.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Where one cover comes from; [key] names it in the cache, so it must not hold a secret. */
data class Cover(val key: String, val url: String, val headers: Map<String, String> = emptyMap())

/** The thumbnail of a video; for a song, its centre is the album cover. Sent without cookies. */
fun songCover(videoId: String) = Cover("song:$videoId", "https://i.ytimg.com/vi/$videoId/mqdefault.jpg")

/**
 * Cover images on disk, a few downloads at a time. A missing cover is never an error: the list
 * simply shows its placeholder.
 */
class CoverStore(
    private val folder: File,
    private val limit: Int = 600,
    private val fetch: (Cover) -> ByteArray = ::download,
) {
    private val slots = Semaphore(4)
    private val downloads = List(32) { Mutex() }
    private var fileCount: Int? = null

    @Volatile
    var generation = 0
        private set

    suspend fun load(cover: Cover): ByteArray? =
        withContext(Dispatchers.IO) {
            val started = generation
            val file = File(folder, name(cover.key))
            read(file)?.let { return@withContext it }
            // Let transient rows leave composition before spending a network slot on them.
            delay(100)
            val gate = downloads[(cover.key.hashCode() and Int.MAX_VALUE) % downloads.size]
            gate.withLock {
                if (started != generation) return@withLock null
                read(file)?.let { return@withLock it }
                slots.withPermit {
                    ensureActive()
                    if (started != generation) return@withPermit null
                    try {
                        fetch(cover).also { store(file, it, started) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }

    private fun read(file: File): ByteArray? =
        runCatching { file.takeIf { it.isFile }?.readBytes() }.getOrNull()

    @Synchronized
    fun clear() {
        generation++
        folder.listFiles()?.forEach { it.delete() }
        fileCount = null
    }

    @Synchronized
    private fun store(file: File, bytes: ByteArray, started: Int) {
        if (started != generation) return
        // A full phone only costs the cache.
        runCatching {
            folder.mkdirs()
            val count = fileCount ?: folder.listFiles().orEmpty().count { !it.name.endsWith(".tmp") }
            val exists = file.isFile
            val temporary = File(file.path + ".tmp")
            try {
                temporary.writeBytes(bytes)
                if (!temporary.renameTo(file)) return
            } finally {
                temporary.delete()
            }
            val total = count + if (exists) 0 else 1
            fileCount = total
            if (total > limit) {
                val files = folder.listFiles().orEmpty().filterNot { it.name.endsWith(".tmp") }
                val deleted = files.sortedBy { it.lastModified() }.take(total - limit * 3 / 4).count { it.delete() }
                fileCount = files.size - deleted
            }
        }
    }

    private fun name(key: String): String {
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        return buildString(hash.size * 2) {
            for (byte in hash) {
                val value = byte.toInt() and 0xff
                append((value shr 4).digitToChar(16))
                append((value and 15).digitToChar(16))
            }
        }
    }

    private companion object {
        const val MAX_BYTES = 2 * 1024 * 1024

        fun download(cover: Cover): ByteArray {
            val request = URL(cover.url).openConnection() as HttpURLConnection
            try {
                request.connectTimeout = 10_000
                request.readTimeout = 15_000
                // Headers may hold a token: never follow it to another address.
                request.instanceFollowRedirects = cover.headers.isEmpty()
                cover.headers.forEach(request::setRequestProperty)
                if (request.responseCode != 200) throw IOException("HTTP ${request.responseCode}")
                val out = ByteArrayOutputStream()
                request.inputStream.use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (out.size() + count > MAX_BYTES) throw IOException("Cover too large")
                        out.write(buffer, 0, count)
                    }
                }
                return out.toByteArray()
            } finally {
                request.disconnect()
            }
        }
    }
}
