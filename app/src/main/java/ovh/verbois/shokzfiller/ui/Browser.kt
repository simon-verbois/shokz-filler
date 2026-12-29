package ovh.verbois.shokzfiller.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.core.Track
import ovh.verbois.shokzfiller.player.Playable
import ovh.verbois.shokzfiller.player.Source
import ovh.verbois.shokzfiller.search.Playlist

/** A list being loaded or shown. */
data class Listing<T>(val items: List<T>? = null, val loading: Boolean = false, val error: String = "")

enum class Sort(val label: Int) {
    Original(R.string.original_order),
    Title(R.string.title),
    Artist(R.string.artist),
    Duration(R.string.duration),
}

fun List<Track>.sortedFor(sort: Sort, filter: String): List<Track> {
    val words = filter.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    val kept =
        if (words.isEmpty()) this
        else filter { track -> "${track.title} ${track.artist} ${track.album}".lowercase().let { text -> words.all { it in text } } }
    return when (sort) {
        Sort.Original -> kept
        Sort.Title -> kept.sortedBy { it.title.lowercase() }
        Sort.Artist -> kept.sortedBy { it.artist.lowercase() }
        Sort.Duration -> kept.sortedBy { it.seconds }
    }
}

/** A playlist or an artist opened on top of the music tabs. */
class Detail(val title: String, val playlist: String?, val artist: String?) {
    var listing by mutableStateOf(Listing<Track>(loading = true))
}

/** Everything the music page shows; kept here so that it survives rotation and page changes. */
class Browser(private val app: ShokzApp) {
    var region by mutableStateOf("")
        private set
    var local by mutableStateOf(Listing<Track>())
    var world by mutableStateOf(Listing<Track>())
    var library by mutableStateOf(Listing<Playlist>(app.playlists.playlists()))
    var searching by mutableStateOf(false)
    var query by mutableStateOf("")
    var songs by mutableStateOf(Listing<Track>())
    var found by mutableStateOf(Listing<Playlist>())
    val details = mutableStateListOf<Detail>()
    var sort by mutableStateOf(Sort.Original)
    var filter by mutableStateOf("")
    /** The send list, in the order the songs will play. */
    val selection = mutableStateListOf<Track>()
    var message by mutableStateOf("")
    private val expanding = mutableStateMapOf<String, Boolean>()
    private var searchJob: Job? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        // One chart after the other: they share songs, and YouTube dislikes bursts.
        val first = loadTop(world = false)
        app.scope.launch {
            first.join()
            if (local.error.isEmpty()) loadTop(world = true)
        }
        if (app.youtubeCookies.value != null) loadLibrary()
    }

    fun loadTop(world: Boolean, force: Boolean = false): Job =
        app.scope.launch {
            val code = if (world) "ZZ" else app.region()
            if (!world) region = code
            fun set(value: Listing<Track>) {
                if (world) this@Browser.world = value else local = value
            }
            val cached = app.charts.get(code)
            if (cached != null && !force) return@launch set(Listing(cached))
            set(Listing(cached ?: (if (world) this@Browser.world else local).items, loading = true))
            load({ app.music.top(code).also { app.charts.put(code, it) } }, cached) { set(it) }
        }

    fun loadLibrary() {
        if (app.youtubeCookies.value == null) return
        app.scope.launch {
            val before = library.items
            library = Listing(before, loading = true)
            load({ app.music.libraryPlaylists().also(app.playlists::savePlaylists) }, before) { library = it }
        }
    }

    fun accountChanged() {
        details.clear()
        library = Listing()
        loadLibrary()
    }

    private suspend fun <T> load(fetch: suspend () -> List<T>, fallback: List<T>?, set: (Listing<T>) -> Unit) {
        try {
            set(Listing(fetch()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            set(Listing(fallback, error = e.message ?: app.getString(R.string.could_not_reach_youtube_music)))
        }
    }

    fun search() {
        val text = query.trim()
        if (text.isEmpty()) return
        details.clear()
        searchJob?.cancel()
        songs = Listing(loading = true)
        found = Listing(loading = true)
        searchJob =
            app.scope.launch {
                launch { load({ app.music.songs(text) }, null) { songs = it } }
                launch { load({ app.music.searchPlaylists(text) }, null) { found = it } }
            }
    }

    fun closeSearch() {
        searchJob?.cancel()
        searching = false
        query = ""
        songs = Listing()
        found = Listing()
    }

    fun open(playlist: Playlist) {
        val detail = Detail(playlist.title, playlist.id, null)
        detail.listing = Listing(app.playlists.tracks(playlist.id), loading = true)
        details.add(detail)
        refresh(detail)
    }

    /** More songs of an artist, on top of the current page. */
    fun openArtist(name: String) {
        if (details.lastOrNull()?.artist == name) return
        val detail = Detail(name, null, name)
        details.add(detail)
        refresh(detail)
    }

    fun refresh(detail: Detail) {
        app.scope.launch {
            val before = detail.listing.items
            detail.listing = Listing(before, loading = true)
            load({
                if (detail.playlist != null) {
                    app.music.playlist(detail.playlist).also { tracks ->
                        // Only the account's own lists are worth remembering.
                        if (library.items?.any { it.id == detail.playlist } == true) {
                            app.playlists.saveTracks(detail.playlist, tracks)
                        }
                    }
                } else {
                    app.music.songs(detail.artist!!)
                }
            }, before) { detail.listing = it }
        }
    }

    fun back(): Boolean {
        if (details.isNotEmpty()) {
            details.removeAt(details.lastIndex)
            return true
        }
        if (searching) {
            closeSearch()
            return true
        }
        return false
    }

    fun selected(track: Track) = selection.any { it.videoId == track.videoId }

    fun toggle(track: Track) {
        if (!selection.removeAll { it.videoId == track.videoId }) selection.add(track)
    }

    fun add(tracks: List<Track>) {
        val present = selection.mapTo(HashSet()) { it.videoId }
        selection.addAll(tracks.filter { present.add(it.videoId) })
    }

    fun expanding(playlist: String) = expanding[playlist] == true

    /** Adds every song of a playlist to the send list without opening it. */
    fun add(playlist: Playlist) {
        if (expanding(playlist.id)) return
        expanding[playlist.id] = true
        app.scope.launch {
            try {
                add(app.playlists.tracks(playlist.id) ?: app.music.playlist(playlist.id))
                suggested = playlist.title
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: app.getString(R.string.could_not_load_this_playlist)
            } finally {
                expanding.remove(playlist.id)
            }
        }
    }

    /** The folder name proposed when sending: the playlist the songs come from. */
    var suggested by mutableStateOf("")

    /** Downloads a song to listen to it; kept until the application closes. */
    fun playable(track: Track) =
        Playable("song:${track.videoId}", "${track.title} — ${track.artist}") { progress ->
            val folder = File(app.cacheDir, "listen/${track.videoId}")
            val existing = folder.listFiles()?.firstOrNull { it.name.startsWith("source.") && !it.name.endsWith(".part") }
            Source.Local(existing ?: app.engine.download(track, folder, progress))
        }
}
