package ovh.verbois.shokzfiller.books

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ovh.verbois.shokzfiller.core.AudioSource
import ovh.verbois.shokzfiller.core.Audiobook
import ovh.verbois.shokzfiller.core.Audiobooks

data class Connection(val server: String, val username: String, val token: String)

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
class Audiobookshelf(val connection: Connection) : BookServer {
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
        url(source.path) to mapOf("Authorization" to "Bearer ${connection.token}")

    override suspend fun book(id: String): Audiobook =
        Audiobooks.parse(json("/api/items/${encode(id)}?expanded=1"))

    override suspend fun download(source: AudioSource, output: File, progress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            val partial = File(output.path + ".part")
            val request = open(url(source.path), connection.token)
            try {
                check(request)
                val expected = source.size.takeIf { it > 0 } ?: request.contentLengthLong
                output.parentFile?.mkdirs()
                if (expected > 0 && (output.parentFile?.usableSpace ?: Long.MAX_VALUE) < expected) {
                    throw IOException("Not enough free space on the phone")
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
                    throw IOException("The audiobook download is incomplete")
                }
                if (!partial.renameTo(output)) throw IOException("Could not store the download")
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
        val server = URL(connection.server)
        val prefix = server.path.trimEnd('/')
        if (prefix.isNotEmpty() && path.startsWith("$prefix/")) {
            return "${server.protocol}://${server.authority}$path"
        }
        return connection.server + "/" + path.trimStart('/')
    }

    private suspend fun json(path: String): JSONObject =
        runInterruptible(Dispatchers.IO) {
            val request = open(connection.server + path, connection.token)
            try {
                check(request)
                JSONObject(request.inputStream.bufferedReader().use { it.readText() })
            } finally {
                request.disconnect()
            }
        }

    companion object {
        fun serverUrl(value: String): String {
            val text = value.trim().trimEnd('/')
            val url = runCatching { URL(if ("://" in text) text else "https://$text") }.getOrNull()
            require(url != null && url.protocol in setOf("http", "https") && url.host.isNotEmpty() &&
                url.userInfo == null && url.query == null && url.ref == null) {
                "Enter a server address like https://books.example.org"
            }
            return url.toString()
        }

        suspend fun login(server: String, username: String, password: String): Connection =
            runInterruptible(Dispatchers.IO) {
                val address = serverUrl(server)
                require(username.isNotBlank() && password.isNotEmpty()) { "Enter the username and password" }
                val request = open("$address/login", null)
                try {
                    request.doOutput = true
                    request.setRequestProperty("Content-Type", "application/json")
                    val body = JSONObject().put("username", username).put("password", password)
                    request.outputStream.use { it.write(body.toString().toByteArray()) }
                    check(request)
                    val data = JSONObject(request.inputStream.bufferedReader().use { it.readText() })
                    val user = data.getJSONObject("user")
                    val token = user.optString("token").ifEmpty { user.optString("accessToken") }
                    if (token.isEmpty()) throw IOException("Invalid Audiobookshelf login response")
                    if (user.optJSONObject("permissions")?.optBoolean("download") == false) {
                        throw IOException("This account is not allowed to download")
                    }
                    Connection(address, username, token)
                } finally {
                    request.disconnect()
                }
            }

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
                401, 403 -> throw IOException("Audiobookshelf rejected the credentials; sign in again")
                404 -> throw IOException("Not found on the Audiobookshelf server")
                else -> throw IOException("Audiobookshelf answered HTTP $status")
            }
        }

        private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
