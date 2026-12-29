package ovh.verbois.shokzfiller.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.queue.Item
import ovh.verbois.shokzfiller.queue.Stage

private val Stage.label: Int
    get() =
        when (this) {
            Stage.Queued -> R.string.queued
            Stage.Downloading -> R.string.downloading
            Stage.Converting -> R.string.converting
            Stage.Waiting -> R.string.waiting
            Stage.Transferring -> R.string.copying
            Stage.Complete -> R.string.complete
            Stage.Skipped -> R.string.skipped
            Stage.Failed -> R.string.failed
            Stage.Cancelled -> R.string.cancelled
            Stage.Interrupted -> R.string.interrupted
        }

@Composable
fun TransfersScreen(app: ShokzApp, actions: Actions) {
    val items by app.queue.items.collectAsState()
    val selected = remember { mutableStateListOf<String>() }
    selected.retainAll(items.map { it.id }.toSet())
    GlassPage({
        if (selected.isNotEmpty()) {
            GlassTopBar(
                title = { Text(stringResource(R.string.selected_count, selected.size), maxLines = 1) },
                navigation = { IconButton({ selected.clear() }) { Icon(Icons.Default.Close, stringResource(R.string.cancel_selection)) } },
            )
            GlassBox(Modifier.align(Alignment.End)) {
                Row(Modifier.padding(horizontal = 4.dp)) {
                    TextButton({
                        app.queue.retry(selected.toList())
                        selected.clear()
                    }, enabled = items.any { it.id in selected && it.retryable }) { Text(stringResource(R.string.retry)) }
                    TextButton({
                        app.queue.cancel(selected.toList())
                        selected.clear()
                    }, enabled = items.any { it.id in selected && it.stage.active }) { Text(stringResource(R.string.cancel)) }
                }
            }
        } else {
            val done = items.count { !it.stage.active }
            GlassTopBar(
                title = { Title(stringResource(R.string.transfers), if (items.isEmpty()) "" else stringResource(R.string.transfers_finished_count, done, items.size)) },
                navigation = { Logo() },
            ) {
                OverflowMenu(
                    listOf(
                        MenuItem(stringResource(R.string.retry_all_failed), items.any { it.retryable }) {
                            app.queue.retry(items.map { it.id })
                        },
                        MenuItem(stringResource(R.string.cancel_all), items.any { it.stage.active }) { app.queue.cancel(items.map { it.id }) },
                        MenuItem(stringResource(R.string.clear_finished), done > 0, onClick = app.queue::clearFinished),
                    ))
                IconButton(actions.settings) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
            }
        }
    }) {
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(LocalListPadding.current)) {
                Hint(stringResource(R.string.songs_and_books_you_send_appear_here))
            }
            return@GlassPage
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = LocalListPadding.current) {
            items(items, key = { it.id }) { item ->
                fun mark() {
                    if (!selected.remove(item.id)) selected.add(item.id)
                }
                TransferLine(app, item, item.id in selected) { mark() }
            }
        }
    }
}

@Composable
private fun TransferLine(app: ShokzApp, item: Item, marked: Boolean, mark: () -> Unit) {
    Column(
        if (marked) Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)) else Modifier) {
        val where = item.folder?.let { " · $it" }.orEmpty()
        Line(item.title, item.subtitle + where, onClick = mark) {
            if (item.stage.active) {
                IconButton({ app.queue.cancel(listOf(item.id)) }) { Icon(Icons.Default.Close, stringResource(R.string.cancel)) }
            } else if (item.retryable) {
                IconButton({ app.queue.retry(listOf(item.id)) }) { Icon(Icons.Default.Refresh, stringResource(R.string.retry)) }
            }
        }
        Text(
            listOf(stringResource(item.stage.label), item.note?.let { stringResource(it.resource) } ?: item.message).filter { it.isNotEmpty() }.joinToString(" · "),
            Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.bodySmall,
            color =
                when (item.stage) {
                    Stage.Failed -> MaterialTheme.colorScheme.error
                    Stage.Complete -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
        if (item.stage.active) {
            LinearProgressIndicator({ item.progress }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        }
    }
}
