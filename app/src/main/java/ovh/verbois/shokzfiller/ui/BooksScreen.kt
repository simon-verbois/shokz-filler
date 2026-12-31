package ovh.verbois.shokzfiller.ui

import androidx.compose.foundation.layout.Box
import ovh.verbois.shokzfiller.data.Cover
import ovh.verbois.shokzfiller.data.songCover
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.core.Audiobook

@Composable
fun BooksScreen(app: ShokzApp, actions: Actions) {
    val books = app.books
    val connection by app.connection.collectAsState()
    LaunchedEffect(connection) { books.start() }
    GlassPage(
        modifier = Modifier.tourTarget("books"),
        header = {
            if (books.searching) {
                SearchBar(books.query, stringResource(R.string.title_or_author), { books.query = it }, { books.show(0) }, books::closeSearch)
            } else {
                GlassTopBar(title = { BarTitle(stringResource(R.string.audiobookshelf)) }) {
                    if (connection != null) {
                        IconButton({ books.searching = true }) { Icon(Icons.Default.Search, stringResource(R.string.search)) }
                    }
                    IconButton(actions.settings) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
                }
            }
            val libraries = books.libraries.items.orEmpty()
            if (connection != null && libraries.size > 1) {
                val current = libraries.indexOf(books.library).coerceAtLeast(0)
                GlassTabs(libraries.map { it.name }, current) { books.select(libraries[it]) }
            }
        },
    ) {
        if (connection == null) {
            Box(Modifier.fillMaxSize().padding(LocalListPadding.current)) {
                Hint(stringResource(R.string.connect_your_audiobookshelf_server_to_send_audiobooks), stringResource(R.string.connect), actions.settings)
            }
            return@GlassPage
        }
        val librariesReady = !books.libraries.items.isNullOrEmpty()
        GlassList(
            if (librariesReady) books.page else books.libraries,
            stringResource(if (librariesReady) R.string.no_audiobook_found else R.string.no_audiobook_library_on_this_server),
            {
                if (librariesReady) {
                    books.show(books.number, force = true)
                } else {
                    books.reset()
                    books.start()
                }
            },
        ) {
            items(books.page.items.orEmpty().distinctBy { it.id }, key = { it.id }) { book -> BookLine(app, book) }
            if (books.pages > 1) {
                item {
                    Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                        IconButton({ books.show(books.number - 1) }, enabled = books.number > 0) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous_page))
                        }
                        Text(stringResource(R.string.page_number, books.number + 1, books.pages))
                        IconButton({ books.show(books.number + 1) }, enabled = books.number + 1 < books.pages) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_page))
                        }
                    }
                }
            }
        }
    }
}

private fun length(seconds: Double): String {
    val minutes = (seconds / 60).toInt()
    return if (minutes <= 0) "" else if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
}

@Composable
private fun BookLine(app: ShokzApp, book: Audiobook) {
    val books = app.books
    val selected = books.selected(book)
    Line(
        book.title,
        listOf(book.author, length(book.duration)).filter { it.isNotEmpty() }.joinToString(" · "),
        if (selected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)) else Modifier,
        onClick = { books.toggle(book) },
        leading = { CoverButton(app, bookCover(app, book.id), books.playable(book)) },
    ) {
        IconButton({ books.toggle(book) }) {
            Icon(
                if (selected) Icons.Default.Check else Icons.Default.Add,
                if (selected) stringResource(R.string.remove_from_the_send_list) else stringResource(R.string.add_to_the_send_list),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** The cover served by the connected server, with the session token in a header only. */
fun bookCover(app: ShokzApp, id: String): Cover? =
    app.connection.value?.let { server ->
        val (url, headers) = server.cover(id)
        Cover("book:${server.server}:$id", url, headers)
    }

/** The cover of what the player holds, from its identity. */
fun playerCover(app: ShokzApp, id: String): Cover? =
    when {
        id.startsWith("song:") -> songCover(id.removePrefix("song:"))
        id.startsWith("book:") -> bookCover(app, id.removePrefix("book:"))
        else -> null
    }

/** The same in high definition; not every video has one. */
fun largeCover(id: String): Cover? =
    if (id.startsWith("song:")) {
        Cover("large:$id", "https://i.ytimg.com/vi/${id.removePrefix("song:")}/maxresdefault.jpg")
    } else {
        null
    }

/** What will be spoken, shown before the export. */
@Composable
fun BookReview(app: ShokzApp, onDismiss: () -> Unit, onSend: () -> Unit) {
    val config by app.settings.config.collectAsState()
    val options = config.books
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.send_audiobooks_count, app.books.selection.size)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    Text(stringResource(R.string.each_book_becomes_a_folder_with_one),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(app.books.selection) { book ->
                    Column(Modifier.padding(top = 12.dp)) {
                        Text(book.title, style = MaterialTheme.typography.titleSmall)
                        val first = runCatching { options.text(1, book.title, book.author) }.getOrElse { it.message.orEmpty() }
                        val next = runCatching { options.text(2, book.title, book.author) }.getOrElse { it.message.orEmpty() }
                        val noAnnouncement = stringResource(R.string.no_announcement)
                        val firstPreview = first.ifEmpty { noAnnouncement }
                        val nextPreview = next.ifEmpty { noAnnouncement }
                        Text(stringResource(R.string.chapter_one_preview, firstPreview), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.chapter_two_preview, nextPreview), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onSend) { Text(stringResource(R.string.send)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
