package ovh.verbois.shokzfiller.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.core.Audiobook

@Composable
fun BooksScreen(app: ShokzApp, actions: Actions) {
    val books = app.books
    val connection by app.connection.collectAsState()
    LaunchedEffect(connection) { books.start() }
    Column(Modifier.fillMaxSize().tourTarget("books")) {
        if (books.searching) {
            SearchBar(books.query, "Title or author", { books.query = it }, { books.show(0) }, books::closeSearch)
        } else {
            TopAppBar(
                navigationIcon = { Logo() },
                title = { Text("Audiobookshelf") },
                actions = {
                    if (connection != null) {
                        IconButton({ books.searching = true }) { Icon(Icons.Default.Search, "Search") }
                        OverflowMenu(listOf(MenuItem("Refresh") { books.show(books.number, force = true) }))
                    }
                    IconButton(actions.settings) { Icon(Icons.Default.Settings, "Settings") }
                },
            )
        }
        if (connection == null) {
            Hint("Connect your Audiobookshelf server to send audiobooks, one MP3 per chapter.", "Connect", actions.settings)
            return@Column
        }
        val libraries = books.libraries.items.orEmpty()
        ListStatus(books.libraries, "No audiobook library on this server") {
            books.reset()
            books.start()
        }
        if (libraries.size > 1) {
            val current = libraries.indexOf(books.library).coerceAtLeast(0)
            PrimaryScrollableTabRow(current, edgePadding = 8.dp) {
                libraries.forEach { library ->
                    Tab(library == books.library, { books.select(library) }, text = { Text(library.name) },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        ListStatus(books.page, "No audiobook found") { books.show(books.number, force = true) }
        LazyColumn(Modifier.weight(1f)) {
            items(books.page.items.orEmpty(), key = { it.id }) { book -> BookLine(app, book) }
        }
        if (books.pages > 1) {
            Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                IconButton({ books.show(books.number - 1) }, enabled = books.number > 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous page")
                }
                Text("Page ${books.number + 1} of ${books.pages}")
                IconButton({ books.show(books.number + 1) }, enabled = books.number + 1 < books.pages) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next page")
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
        Modifier.background(
            if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
        onClick = { books.toggle(book) },
        leading = { PlayButton(app, books.playable(book)) },
    ) {
        Checkbox(selected, { books.toggle(book) })
    }
}

/** What will be spoken, shown before the export. */
@Composable
fun BookReview(app: ShokzApp, onDismiss: () -> Unit, onSend: () -> Unit) {
    val config by app.settings.config.collectAsState()
    val options = config.books
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send ${app.books.selection.size} audiobook(s)") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    Text("Each book becomes a folder with one MP3 per chapter.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(app.books.selection) { book ->
                    Column(Modifier.padding(top = 12.dp)) {
                        Text(book.title, style = MaterialTheme.typography.titleSmall)
                        val first = runCatching { options.text(1, book.title, book.author) }.getOrElse { it.message.orEmpty() }
                        val next = runCatching { options.text(2, book.title, book.author) }.getOrElse { it.message.orEmpty() }
                        Text("Chapter 1: " + first.ifEmpty { "no announcement" }, style = MaterialTheme.typography.bodySmall)
                        Text("Chapter 2: " + next.ifEmpty { "no announcement" }, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onSend) { Text("Send") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
