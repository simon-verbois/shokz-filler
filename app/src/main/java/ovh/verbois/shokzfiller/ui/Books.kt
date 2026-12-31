package ovh.verbois.shokzfiller.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.books.Audiobookshelf
import ovh.verbois.shokzfiller.books.BookPage
import ovh.verbois.shokzfiller.books.Library
import ovh.verbois.shokzfiller.core.Audiobook
import ovh.verbois.shokzfiller.data.displayMessage
import ovh.verbois.shokzfiller.player.Playable
import ovh.verbois.shokzfiller.player.Source

/** Everything the audiobook page shows. */
class Books(private val app: ShokzApp) {
    var libraries by mutableStateOf(Listing<Library>())
    var library by mutableStateOf<Library?>(null)
        private set
    var page by mutableStateOf(Listing<Audiobook>())
    var number by mutableStateOf(0)
        private set
    var pages by mutableStateOf(1)
        private set
    var searching by mutableStateOf(false)
    var query by mutableStateOf("")
    val selection = mutableStateListOf<Audiobook>()
    var message by mutableStateOf("")
    var sending by mutableStateOf(false)
        private set
    private val cache = HashMap<String, BookPage>()
    private var job: Job? = null
    private var librariesJob: Job? = null

    private val server: Audiobookshelf? get() = app.connection.value

    fun reset() {
        librariesJob?.cancel()
        job?.cancel()
        cache.clear()
        selection.clear()
        libraries = Listing()
        library = null
        page = Listing()
        number = 0
        pages = 1
    }

    fun start() {
        val server = server ?: return
        if (libraries.items != null || libraries.loading) return
        libraries = Listing(loading = true)
        librariesJob = app.scope.launch {
            try {
                val found = server.libraries()
                libraries = Listing(found)
                found.firstOrNull()?.let(::select)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                libraries = Listing(error = e.displayMessage(app) ?: app.getString(R.string.could_not_reach_audiobookshelf))
            }
        }
    }

    fun select(value: Library) {
        if (library == value && page.items != null) return
        library = value
        show(0)
    }

    fun show(wanted: Int, force: Boolean = false) {
        val server = server ?: return
        val shelf = library ?: return
        val text = query.trim()
        val key = "${shelf.id}/$wanted/$text"
        job?.cancel()
        number = wanted
        if (force) cache.clear()
        cache[key]?.let {
            page = Listing(it.books)
            pages = it.pages
            return
        }
        // Refreshed, the page stays on screen until the new one is there.
        val shown = page.items.takeIf { force }
        page = Listing(shown, loading = true)
        job =
            app.scope.launch {
                try {
                    val result = server.books(shelf.id, text, wanted)
                    cache[key] = result
                    page = Listing(result.books)
                    pages = result.pages
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    page = Listing(shown, error = e.displayMessage(app) ?: app.getString(R.string.could_not_reach_audiobookshelf))
                }
            }
    }

    fun closeSearch() {
        searching = false
        if (query.isNotEmpty()) {
            query = ""
            show(0)
        }
    }

    fun selected(book: Audiobook) = selection.any { it.id == book.id }

    fun toggle(book: Audiobook) {
        if (!selection.removeAll { it.id == book.id }) selection.add(book)
    }

    fun export() {
        val server = server ?: return
        if (sending || selection.isEmpty()) return
        sending = true
        val chosen = selection.toList()
        app.scope.launch {
            try {
                app.export(chosen, server)
                selection.clear()
                message = app.getString(R.string.added_to_transfers)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.displayMessage(app) ?: app.getString(R.string.the_book_could_not_be_prepared)
            } finally {
                sending = false
            }
        }
    }

    fun playable(book: Audiobook) =
        Playable("book:${book.id}", book.title, book.author) {
            val server = server ?: error(app.getString(R.string.connect_audiobookshelf_first))
            val source = server.book(book.id).sources.firstOrNull() ?: error(app.getString(R.string.this_book_has_no_audio_file))
            val (url, headers) = server.stream(source)
            Source.Content(android.net.Uri.parse(url), headers)
        }
}
