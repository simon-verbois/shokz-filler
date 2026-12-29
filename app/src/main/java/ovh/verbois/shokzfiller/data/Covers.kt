package ovh.verbois.shokzfiller.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
    @Volatile private var generation = 0

    suspend fun load(cover: Cover): ByteArray? =
        withContext(Dispatchers.IO) {
            val file = File(folder, name(cover.key))
            runCatching { file.takeIf { it.isFile }?.readBytes() }.getOrNull()?.let { return@withContext it }
            slots.withPermit {
                ensureActive()
                val started = generation
                try {
                    fetch(cover).also { if (started == generation) store(file, it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }

    @Synchronized
    fun clear() {
        generation++
        folder.listFiles()?.forEach { it.delete() }
    }

    @Synchronized
    private fun store(file: File, bytes: ByteArray) {
        // A full phone only costs the cache.
        runCatching {
            folder.mkdirs()
            val temporary = File(file.path + ".tmp")
            temporary.writeBytes(bytes)
            temporary.renameTo(file)
            val files = folder.listFiles().orEmpty()
            if (files.size > limit) files.sortedBy { it.lastModified() }.take(files.size - limit * 3 / 4).forEach { it.delete() }
        }
    }

    private fun name(key: String) =
        MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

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
