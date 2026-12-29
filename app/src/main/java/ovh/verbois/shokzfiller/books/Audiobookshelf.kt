package ovh.verbois.shokzfiller.books

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.core.AudioSource
import ovh.verbois.shokzfiller.core.Audiobook
import ovh.verbois.shokzfiller.core.Audiobooks
import ovh.verbois.shokzfiller.data.LocalizedArgumentException
import ovh.verbois.shokzfiller.data.LocalizedIOException

class Connection(
    val server: String,
    val username: String,
    val token: String,
    val refreshToken: String? = null,
)

data class Library(val id: String, val name: String)

data class BookPage(val books: List<Audiobook>, val total: Int, val page: Int) {
    val pages: Int get() = if (total <= PAGE) 1 else (total + PAGE - 1) / PAGE
}

const val PAGE = 50

interface BookServer {
    suspend fun libraries(): List<Library>

    suspend fun books(libraryId: String, query: String, page: Int): BookPage

    suspend fun book(id: String): Audiobook

    suspend fun download(source: AudioSource, output: File, progress: (Float) -> Unit)
}

/** Read-only Audiobookshelf API. Secrets never enter URLs or error messages. */
class Audiobookshelf(
    connection: Connection,
    private val saveRefresh: (Audiobookshelf, Connection) -> Unit = { _, _ -> },
) : BookServer {
    val server = connection.server
    val username = connection.username
    @Volatile private var session = connection
    private val refreshLock = Mutex()

    override suspend fun libraries(): List<Library> {
        val list = json("/api/libraries").getJSONArray("libraries")
        return (0 until list.length())
            .map(list::getJSONObject)
            .filter { it.optString("mediaType") == "book" }
            .map { Library(it.getString("id"), it.optString("name", "Books")) }
    }

    override suspend fun books(libraryId: String, query: String, page: Int): BookPage {
        val path = "/api/libraries/${encode(libraryId)}"
        val searching = query.isNotBlank()
        val data =
            if (searching) {
                json("$path/search?limit=100&q=${encode(query.trim())}")
            } else {
                json("$path/items?page=$page&limit=$PAGE&minified=1&sort=media.metadata.title&collapseseries=0")
            }
        val entries = data.optJSONArray(if (searching) "book" else "results") ?: return BookPage(emptyList(), 0, 0)
        val books =
            (0 until entries.length()).map {
                val entry = entries.getJSONObject(it)
                // Listings have no file details: parse the description only.
                val item = entry.optJSONObject("libraryItem") ?: entry
                val media = item.optJSONObject("media") ?: JSONObject()
                val metadata = media.optJSONObject("metadata") ?: JSONObject()
                Audiobook(
                    item.getString("id"),
                    metadata.optString("title", "Untitled audiobook"),
                    metadata.optString("authorName"),
                    media.optDouble("duration", 0.0),
                )
            }
        return BookPage(books, if (searching) books.size else data.optInt("total", books.size), page)
    }

    /** Address and headers that read one source file, for playback. */
    fun stream(source: AudioSource): Pair<String, Map<String, String>> =
        url(source.path) to mapOf("Authorization" to "Bearer ${session.token}")

    /** Address and headers of a book's cover. */
    fun cover(id: String): Pair<String, Map<String, String>> =
        "$server/api/items/${encode(id)}/cover?width=240&format=jpeg" to
            mapOf("Authorization" to "Bearer ${session.token}")

    override suspend fun book(id: String): Audiobook =
        Audiobooks.parse(json("/api/items/${encode(id)}?expanded=1"))

    override suspend fun download(source: AudioSource, output: File, progress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            val partial = File(output.path + ".part")
            val request = authorized(url(source.path))
            try {
                val expected = source.size.takeIf { it > 0 } ?: request.contentLengthLong
                output.parentFile?.mkdirs()
                if (expected > 0 && (output.parentFile?.usableSpace ?: Long.MAX_VALUE) < expected) {
                    throw LocalizedIOException(R.string.audiobookshelf_storage_full, "Not enough free space on the phone")
                }
                var copied = 0L
                request.inputStream.use { input ->
                    partial.outputStream().use { sink ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            sink.write(buffer, 0, count)
                            copied += count
                            if (expected > 0) progress((copied.toFloat() / expected).coerceAtMost(1f))
                        }
                    }
                }
                if (copied == 0L || (source.size > 0 && copied != source.size)) {
                    throw LocalizedIOException(R.string.audiobookshelf_download_incomplete, "The audiobook download is incomplete")
                }
                if (!partial.renameTo(output)) throw LocalizedIOException(R.string.audiobookshelf_download_save_failed, "Could not store the download")
            } finally {
                partial.delete()
                request.disconnect()
            }
        }

    /** A path on the configured server only, so the token is never sent anywhere else. */
    private fun url(path: String): String {
        require(!path.contains("://") && !path.startsWith("//") && ".." !in path.split('/')) {
            "Unsafe download address"
        }
        val base = URL(server)
        val prefix = base.path.trimEnd('/')
        if (prefix.isNotEmpty() && path.startsWith("$prefix/")) {
            return "${base.protocol}://${base.authority}$path"
        }
        return server + "/" + path.trimStart('/')
    }

    private suspend fun json(path: String): JSONObject =
        withContext(Dispatchers.IO) {
            val request = authorized(server + path)
            try {
                readJson(request)
            } finally {
                request.disconnect()
            }
        }

    private suspend fun authorized(address: String): HttpURLConnection {
        val original = session
        val request = open(address, original.token)
        try {
            if (request.responseCode != 401 || original.refreshToken == null) {
                check(request)
                return request
            }
        } catch (e: Exception) {
            request.disconnect()
            throw e
        }
        request.disconnect()

        val updated = refreshLock.withLock {
            currentCoroutineContext().ensureActive()
            if (session === original) {
                val renewed = refresh(original.refreshToken)
                saveRefresh(this, renewed)
                session = renewed
            }
            session
        }
        currentCoroutineContext().ensureActive()
        val retry = open(address, updated.token)
        try {
            check(retry)
            return retry
        } catch (e: Exception) {
            retry.disconnect()
            throw e
        }
    }

    private fun refresh(token: String): Connection {
        val request = open("$server/auth/refresh", null)
        try {
            request.requestMethod = "POST"
            request.setRequestProperty("x-refresh-token", token)
            check(request)
            val user = readJson(request).optJSONObject("user")
                ?: throw LocalizedIOException(R.string.audiobookshelf_invalid_refresh, "Invalid Audiobookshelf refresh response")
            val access = user.token("accessToken") ?: throw LocalizedIOException(R.string.audiobookshelf_invalid_refresh, "Invalid Audiobookshelf refresh response")
            val refresh = user.token("refreshToken") ?: throw LocalizedIOException(R.string.audiobookshelf_invalid_refresh, "Invalid Audiobookshelf refresh response")
            return Connection(server, username, access, refresh)
        } finally {
            request.disconnect()
        }
    }

    companion object {
        fun serverUrl(value: String): String {
            val text = value.trim().trimEnd('/')
            val url = runCatching { URL(if ("://" in text) text else "https://$text") }.getOrNull()
            if (url == null || url.protocol !in setOf("http", "https") || url.host.isEmpty() ||
                url.userInfo != null || url.query != null || url.ref != null) {
                throw LocalizedArgumentException(R.string.audiobookshelf_invalid_server, "Enter a valid server address")
            }
            return url.toString()
        }

        suspend fun login(server: String, username: String, password: String): Connection =
            runInterruptible(Dispatchers.IO) {
                val address = serverUrl(server)
                if (username.isBlank() || password.isEmpty()) {
                    throw LocalizedIOException(R.string.audiobookshelf_login_required_fields, "Enter the username and password")
                }
                val request = open("$address/login", null)
                try {
                    request.requestMethod = "POST"
                    request.doOutput = true
                    request.setRequestProperty("x-return-tokens", "true")
                    request.setRequestProperty("Content-Type", "application/json")
                    val body = JSONObject().put("username", username).put("password", password)
                    request.outputStream.use { it.write(body.toString().toByteArray()) }
                    check(request)
                    val user = readJson(request).optJSONObject("user")
                        ?: throw LocalizedIOException(R.string.audiobookshelf_invalid_login, "Invalid Audiobookshelf login response")
                    val token = user.token("accessToken") ?: user.token("token")
                        ?: throw LocalizedIOException(R.string.audiobookshelf_invalid_login, "Invalid Audiobookshelf login response")
                    if (user.optJSONObject("permissions")?.optBoolean("download") == false) {
                        throw LocalizedIOException(R.string.audiobookshelf_no_download_permission, "This account is not allowed to download")
                    }
                    Connection(address, username, token, user.token("refreshToken"))
                } finally {
                    request.disconnect()
                }
            }

        private fun readJson(request: HttpURLConnection): JSONObject =
            try {
                JSONObject(request.inputStream.bufferedReader().use { it.readText() })
            } catch (_: JSONException) {
                throw LocalizedIOException(R.string.audiobookshelf_invalid_response, "Audiobookshelf returned an invalid response")
            }

        private fun JSONObject.token(name: String): String? =
            (opt(name) as? String)?.takeIf { it.isNotBlank() }

        private fun open(url: String, token: String?): HttpURLConnection {
            val request = URL(url).openConnection() as HttpURLConnection
            request.connectTimeout = 10_000
            request.readTimeout = 30_000
            request.instanceFollowRedirects = false
            request.setRequestProperty("Accept-Encoding", "identity")
            if (token != null) request.setRequestProperty("Authorization", "Bearer $token")
            return request
        }

        private fun check(request: HttpURLConnection) {
            when (val status = request.responseCode) {
                in 200..299 -> return
                401 -> throw LocalizedIOException(R.string.audiobookshelf_sign_in_again, "Audiobookshelf rejected the credentials; sign in again")
                403 -> throw LocalizedIOException(R.string.audiobookshelf_access_denied, "Audiobookshelf denied access to this resource")
                404 -> throw LocalizedIOException(R.string.audiobookshelf_not_found, "Not found on the Audiobookshelf server")
                else -> throw LocalizedIOException(R.string.audiobookshelf_http_status, "Audiobookshelf answered HTTP $status", status)
            }
        }

        private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
