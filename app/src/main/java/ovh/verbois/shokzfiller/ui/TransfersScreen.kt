package ovh.verbois.shokzfiller.ui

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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.queue.Item
import ovh.verbois.shokzfiller.queue.Stage

private val Stage.label: String
    get() =
        when (this) {
            Stage.Queued -> "Queued"
            Stage.Downloading -> "Downloading"
            Stage.Converting -> "Converting"
            Stage.Waiting -> "Waiting"
            Stage.Transferring -> "Copying"
            Stage.Complete -> "Complete"
            Stage.Skipped -> "Skipped"
            Stage.Failed -> "Failed"
            Stage.Cancelled -> "Cancelled"
        }

private val Stage.retryable get() = this == Stage.Failed || this == Stage.Cancelled

@Composable
fun TransfersScreen(app: ShokzApp, actions: Actions) {
    val items by app.queue.items.collectAsState()
    val selected = remember { mutableStateListOf<String>() }
    selected.retainAll(items.map { it.id }.toSet())
    Column(Modifier.fillMaxSize()) {
        if (selected.isNotEmpty()) {
            TopAppBar(
                navigationIcon = { IconButton({ selected.clear() }) { Icon(Icons.Default.Close, "Cancel selection") } },
                title = { Text("${selected.size} selected") },
                actions = {
                    TextButton({
                        app.queue.retry(selected.toList())
                        selected.clear()
                    }) { Text("Retry") }
                    TextButton({
                        app.queue.cancel(selected.toList())
                        selected.clear()
                    }) { Text("Cancel") }
                },
            )
        } else {
            val done = items.count { !it.stage.active }
            TopAppBar(
                navigationIcon = { Logo() },
                title = { Title("Transfers", if (items.isEmpty()) "" else "$done of ${items.size} finished") },
                actions = {
                    OverflowMenu(
                        listOf(
                            MenuItem("Retry all failed", items.any { it.stage.retryable }) {
                                app.queue.retry(items.map { it.id })
                            },
                            MenuItem("Cancel all", items.any { it.stage.active }) { app.queue.cancel(items.map { it.id }) },
                            MenuItem("Clear finished", done > 0, onClick = app.queue::clearFinished),
                        ))
                    IconButton(actions.settings) { Icon(Icons.Default.Settings, "Settings") }
                },
            )
        }
        if (items.isEmpty()) {
            Hint("Songs and books you send appear here. Files already on the headset are never overwritten.")
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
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
        Modifier.background(if (marked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)) {
        val where = item.folder?.let { " · $it" }.orEmpty()
        Line(item.title, item.subtitle + where, onClick = mark) {
            if (item.stage.active) {
                IconButton({ app.queue.cancel(listOf(item.id)) }) { Icon(Icons.Default.Close, "Cancel") }
            } else if (item.stage.retryable) {
                IconButton({ app.queue.retry(listOf(item.id)) }) { Icon(Icons.Default.Refresh, "Retry") }
            }
        }
        Text(
            listOf(item.stage.label, item.message).filter { it.isNotEmpty() }.joinToString(" · "),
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
