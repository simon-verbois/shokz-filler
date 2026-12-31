package ovh.verbois.shokzfiller.data

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import ovh.verbois.shokzfiller.core.Track
import ovh.verbois.shokzfiller.search.Playlist
import ovh.verbois.shokzfiller.search.SongMemo

private fun Track.json() =
    JSONObject().put("id", videoId).put("title", title).put("artists", JSONArray(artists))
        .put("album", album).put("duration", duration)

private fun JSONArray.tracks(): List<Track> =
    (0 until length()).map(::getJSONObject).map { t ->
        val artists = t.getJSONArray("artists")
        Track(t.getString("id"), t.getString("title"), (0 until artists.length()).map(artists::getString),
            t.optString("album"), t.optString("duration"))
    }

private fun File.store(data: JSONObject) {
    runCatching {
        parentFile?.mkdirs()
        val temporary = File("$path.tmp")
        temporary.writeText(data.toString())
        temporary.renameTo(this)
    }
}

private fun File.load(): JSONObject = runCatching { JSONObject(readText()) }.getOrDefault(JSONObject())

/** Charts seen recently, so that reopening the application shows them without waiting. */
class ChartCache(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val data by lazy { file.load() }

    @Synchronized
    fun get(region: String): List<Track>? {
        val entry = data.optJSONObject(region) ?: return null
        if (clock() - entry.optLong("at") !in 0 until MAX_AGE) return null
        return runCatching { entry.getJSONArray("tracks").tracks().ifEmpty { null } }.getOrNull()
    }

    @Synchronized
    fun put(region: String, tracks: List<Track>) {
        data.put(region, JSONObject().put("at", clock()).put("tracks", JSONArray(tracks.map { it.json() })))
        file.store(data)
    }

    companion object {
        const val MAX_AGE = 6 * 3600 * 1000L
    }
}

/** Which song each chart video plays; charts barely change from one day to the next. */
class SongCache(private val file: File) : SongMemo {
    private val data by lazy { file.load() }

    @Synchronized
    override fun get(videoId: String): List<Track>? = runCatching { data.optJSONArray(videoId)?.tracks() }.getOrNull()

    @Synchronized
    override fun put(videoId: String, song: Track?) {
        // Only matches are kept: a missing song may appear later.
        if (song != null) data.put(videoId, JSONArray().put(song.json()))
    }

    @Synchronized
    override fun save() {
        if (data.length() > LIMIT) data.keys().asSequence().take(data.length() - LIMIT).toList().forEach(data::remove)
        file.store(data)
    }

    private companion object {
        const val LIMIT = 3000
    }
}

/** The account's playlists as last seen; shown at once, then refreshed. */
class PlaylistCache(private val file: File) {
    private val data by lazy { file.load() }

    @Synchronized
    fun playlists(): List<Playlist>? =
        runCatching {
            data.optJSONArray("playlists")?.let { list ->
                (0 until list.length()).map(list::getJSONObject).map {
                    Playlist(it.getString("id"), it.getString("title"), it.optString("count"), it.optString("art"))
                }
            }
        }.getOrNull()

    @Synchronized
    fun tracks(id: String): List<Track>? =
        runCatching { data.optJSONObject("tracks")?.optJSONArray(id)?.tracks()?.distinctBy { it.videoId } }.getOrNull()

    @Synchronized
    fun savePlaylists(playlists: List<Playlist>) {
        data.put("playlists", JSONArray(playlists.map { JSONObject().put("id", it.id).put("title", it.title).put("count", it.count).put("art", it.art) }))
        file.store(data)
    }

    @Synchronized
    fun saveTracks(id: String, tracks: List<Track>) {
        val all = data.optJSONObject("tracks") ?: JSONObject().also { data.put("tracks", it) }
        all.put(id, JSONArray(tracks.map { it.json() }))
        file.store(data)
    }

    /** Forget everything when the account is removed or changed. */
    @Synchronized
    fun clear() {
        data.keys().asSequence().toList().forEach(data::remove)
        file.delete()
    }
}
