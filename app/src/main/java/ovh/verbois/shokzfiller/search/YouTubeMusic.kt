package ovh.verbois.shokzfiller.search

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import ovh.verbois.shokzfiller.core.Track

data class Playlist(val id: String, val title: String, val count: String = "", val art: String = "")

/** Sends one InnerTube request. Replaced by canned answers in tests. */
fun interface Transport {
    suspend fun post(endpoint: String, body: JSONObject): JSONObject
}

/** YouTube is limiting this connection: no point in asking again right away. */
class Refused : IOException("YouTube Music is temporarily limiting requests from your connection. Try again later.")

/** The song each chart video was matched to, so that it is only looked up once. */
interface SongMemo {
    /** Null when never looked up; an empty list when the video has no song. */
    fun get(videoId: String): List<Track>?

    fun put(videoId: String, song: Track?)

    fun save()
}

/** YouTube Music web API: public search and charts, and the account's playlists. */
class YouTubeMusic private constructor(private val memo: SongMemo?, private val transport: Transport) {
    constructor(transport: Transport) : this(null, transport)

    constructor(cookie: () -> String?, memo: SongMemo?) : this(memo, HttpTransport(cookie))

    suspend fun songs(query: String): List<Track> =
        tracks(transport.post("search", JSONObject().put("query", query).put("params", SONGS_FILTER)))

    suspend fun searchPlaylists(query: String): List<Playlist> {
        val response =
            transport.post("search", JSONObject().put("query", query).put("params", PLAYLISTS_FILTER))
        return find(response, ITEM).mapNotNull { item ->
            val id =
                item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                    ?.optString("browseId").orEmpty()
            if (!id.startsWith("VL")) return@mapNotNull null
            fun text(index: Int) = flex(item, index).joinToString("") { it.optString("text") }
            Playlist(id.removePrefix("VL"), text(0).ifEmpty { "Untitled playlist" }, text(1), artwork(item))
        }.distinctBy { it.id }
    }

    /** The country YouTube Music preselects for this connection, or "" when unknown. */
    suspend fun detectRegion(): String {
        val response = transport.post("browse", JSONObject().put("browseId", "FEmusic_charts"))
        val button = find(response, "musicSortFilterButtonRenderer").firstOrNull() ?: return ""
        val name = button.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
        return Regions.code(name)
    }

    /** The Top 100 of [region] ("ZZ" for the world), as songs rather than music videos. */
    suspend fun top(region: String): List<Track> {
        val body =
            JSONObject()
                .put("browseId", "FEmusic_charts")
                .put("formData", JSONObject().put("selectedValues", JSONArray().put(region)))
        val charts = playlists(transport.post("browse", body))
        val chart =
            charts.firstOrNull { it.title.startsWith("Top 100") }
                ?: charts.firstOrNull()
                ?: throw IOException("YouTube Music has no chart for this country")
        val videos = entries(chart.id)
        val limit = Semaphore(LOOKUPS)
        val songs =
            try {
                coroutineScope {
                    videos.map { video ->
                        async { if (video.isVideo) limit.withPermit { songOf(video.track) } else video.track }
                    }.awaitAll()
                }
            } finally {
                // Also what was matched before a refusal: the next try asks for less.
                memo?.save()
            }
        return songs.filterNotNull().distinctBy { it.videoId }.ifEmpty {
            throw IOException("Could not load the current YouTube Music charts")
        }
    }

    /** A playlist can hold a song twice; lists and the send list know a song by its video. */
    suspend fun playlist(id: String): List<Track> = entries(id).map { it.track }.distinctBy { it.videoId }

    /** The signed-in account's playlists, liked songs included. */
    suspend fun libraryPlaylists(): List<Playlist> {
        var response = transport.post("browse", JSONObject().put("browseId", "FEmusic_liked_playlists"))
        if (find(response, "messageRenderer").isNotEmpty() && playlists(response).isEmpty()) return emptyList()
        val all = playlists(response).toMutableList()
        repeat(MAX_PAGES) {
            val token = continuation(response) ?: return all.distinctBy { it.id }
            response = transport.post("browse", JSONObject().put("continuation", token))
            all += playlists(response)
        }
        return all.distinctBy { it.id }
    }

    private class Listed(val track: Track, val isVideo: Boolean)

    private suspend fun entries(playlistId: String): List<Listed> {
        var response = transport.post("browse", JSONObject().put("browseId", "VL$playlistId"))
        val all = mutableListOf<Listed>()
        repeat(MAX_PAGES) {
            // Only the playlist itself: the page also carries suggestions.
            val shelf =
                find(response, "musicPlaylistShelfRenderer").firstOrNull()
                    ?: find(response, "appendContinuationItemsAction").firstOrNull()
                    ?: return all
            all +=
                find(shelf, ITEM).mapNotNull { item ->
                    track(item)?.let { track ->
                        val type = findStrings(item, "musicVideoType").firstOrNull()
                        Listed(track, type != null && type != "MUSIC_VIDEO_TYPE_ATV")
                    }
                }
            val token = continuation(shelf) ?: return all
            response = transport.post("browse", JSONObject().put("continuation", token))
        }
        return all
    }

    /** The song a music video plays; only a same-title, same-artist result is trusted. */
    private suspend fun songOf(video: Track): Track? {
        memo?.get(video.videoId)?.let { return it.firstOrNull() }
        val results =
            try {
                songs("${video.title} ${video.artists.joinToString(" ")}")
            } catch (e: Refused) {
                throw e
            } catch (e: IOException) {
                return null
            }
        val artists = video.artists.map(::plain).toSet()
        val song =
            results.take(5).firstOrNull { song ->
                plain(song.title) == plain(video.title) && song.artists.any { plain(it) in artists }
            }
        memo?.put(video.videoId, song)
        return song
    }

    companion object {
        private const val SONGS_FILTER = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
        private const val PLAYLISTS_FILTER = "Eg-KAQwIABAAGAAgACgBMABqChAEEAMQCRAFEAo%3D"
        private const val ITEM = "musicResponsiveListItemRenderer"
        private const val MAX_PAGES = 50
        private const val LOOKUPS = 6
        private val duration = Regex("(\\d+:)?\\d{1,2}:\\d{2}")
        private val decorations = Regex("[(\\[].*?[)\\]]|\\b(feat|ft)\\b.*$")

        /** A title or artist without what differs between a clip and its song. */
        fun plain(text: String): String =
            Normalizer.normalize(decorations.replace(text.lowercase(Locale.ROOT), " "), Normalizer.Form.NFKD)
                .filter { it.isLetterOrDigit() }

        private fun walk(node: Any?, key: String, found: (Any) -> Unit) {
            when (node) {
                is JSONObject ->
                    node.keys().forEach { name ->
                        val value = node.opt(name)
                        if (name == key && value != null) found(value) else walk(value, key, found)
                    }
                is JSONArray -> (0 until node.length()).forEach { walk(node.opt(it), key, found) }
            }
        }

        private fun find(node: Any?, key: String): List<JSONObject> =
            buildList { walk(node, key) { if (it is JSONObject) add(it) } }

        private fun findStrings(node: Any?, key: String): List<String> =
            buildList { walk(node, key) { if (it is String) add(it) } }

        private fun continuation(node: JSONObject): String? =
            find(node, "continuationCommand").firstOrNull()?.optString("token")?.ifEmpty { null }
                ?: find(node, "nextContinuationData").firstOrNull()?.optString("continuation")?.ifEmpty { null }

        fun tracks(response: JSONObject): List<Track> =
            find(response, ITEM).mapNotNull(::track).distinctBy { it.videoId }

        fun playlists(response: JSONObject): List<Playlist> =
            find(response, "musicTwoRowItemRenderer").mapNotNull { item ->
                val id =
                    item.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")
                        .orEmpty()
                if (!id.startsWith("VL")) return@mapNotNull null
                fun text(key: String) =
                    item.optJSONObject(key)?.optJSONArray("runs")?.let { runs ->
                        (0 until runs.length()).joinToString("") { runs.getJSONObject(it).optString("text") }
                    }.orEmpty()
                Playlist(id.removePrefix("VL"), text("title"), text("subtitle"), artwork(item))
            }

        /** The largest thumbnail of a list entry, or "". */
        private fun artwork(item: JSONObject): String {
            val thumbnails =
                find(item, "musicThumbnailRenderer").firstOrNull()?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            return thumbnails?.optJSONObject(thumbnails.length() - 1)?.optString("url").orEmpty()
        }

        private fun runs(item: JSONObject, columns: String, column: String, index: Int): List<JSONObject> {
            val runs =
                item.optJSONArray(columns)
                    ?.optJSONObject(index)
                    ?.optJSONObject(column)
                    ?.optJSONObject("text")
                    ?.optJSONArray("runs") ?: return emptyList()
            return (0 until runs.length()).map(runs::getJSONObject)
        }

        private fun flex(item: JSONObject, index: Int) =
            runs(item, "flexColumns", "musicResponsiveListItemFlexColumnRenderer", index)

        private fun pageType(run: JSONObject): String =
            findStrings(run, "pageType").firstOrNull().orEmpty()

        private fun track(item: JSONObject): Track? {
            val id = item.optJSONObject("playlistItemData")?.optString("videoId").orEmpty()
            if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return null
            val title = flex(item, 0).firstOrNull()?.optString("text").orEmpty()
            val details = flex(item, 1)
            val texts = details.map { it.optString("text") }
            // Search shows "artists • album • duration"; playlists use separate columns.
            val groups = texts.joinToString("").split(" • ")
            var artists = details.filter { pageType(it).endsWith("ARTIST") }.map { it.getString("text") }
            if (artists.isEmpty()) {
                artists = texts.takeWhile { it.trim() != "•" }.filter { it.trim() !in setOf("", "&", ",") }
            }
            val third = flex(item, 2).joinToString("") { it.optString("text") }
            val album =
                details.firstOrNull { pageType(it).endsWith("ALBUM") }?.optString("text")
                    ?: groups.takeIf { it.size >= 3 }?.get(1)
                    ?: third
            val fixed =
                runs(item, "fixedColumns", "musicResponsiveListItemFixedColumnRenderer", 0)
                    .firstOrNull()?.optString("text").orEmpty()
            return Track(
                videoId = id,
                title = title.ifEmpty { "Untitled" },
                artists = artists,
                album = album,
                duration = texts.lastOrNull { duration.matches(it) } ?: fixed,
            )
        }
    }
}

private class HttpTransport(private val cookie: () -> String?) : Transport {
    override suspend fun post(endpoint: String, body: JSONObject): JSONObject =
        runInterruptible(Dispatchers.IO) { send(endpoint, body) }

    private fun send(endpoint: String, body: JSONObject): JSONObject {
        val date =
            SimpleDateFormat("yyyyMMdd", Locale.ROOT)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .format(Date())
        val client =
            JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.$date.01.00").put("hl", "en")
        body.put("context", JSONObject().put("client", client))
        val connection =
            URL("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Origin", ORIGIN)
            // Cookies only ever go to this fixed host.
            cookie()?.let { cookies ->
                connection.setRequestProperty("Cookie", cookies)
                authorization(cookies, System.currentTimeMillis() / 1000)?.let {
                    connection.setRequestProperty("Authorization", it)
                    connection.setRequestProperty("X-Goog-AuthUser", "0")
                    connection.setRequestProperty("X-Origin", ORIGIN)
                }
            }
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            when (val status = connection.responseCode) {
                200 -> {}
                401 -> throw IOException("Your YouTube session expired; sign out and sign in again")
                403, 429 -> {
                    if (cookie() != null && status == 403) {
                        throw IOException("Your YouTube session expired; sign out and sign in again")
                    }
                    throw Refused()
                }
                else -> throw IOException("YouTube Music answered HTTP $status")
            }
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}

private const val ORIGIN = "https://music.youtube.com"

/** The SAPISIDHASH header the web player sends, or null when not signed in. */
fun authorization(cookies: String, seconds: Long): String? {
    val values =
        cookies.split(';').associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
    val secret = values["__Secure-3PAPISID"] ?: values["SAPISID"] ?: return null
    val hash =
        MessageDigest.getInstance("SHA-1")
            .digest("$seconds $secret $ORIGIN".toByteArray())
            .joinToString("") { "%02x".format(it) }
    return "SAPISIDHASH ${seconds}_$hash"
}
