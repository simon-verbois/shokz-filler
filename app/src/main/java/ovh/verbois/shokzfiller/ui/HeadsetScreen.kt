package ovh.verbois.shokzfiller.ui

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ovh.verbois.shokzfiller.queue.Stage
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.device.Entry

@Composable
fun HeadsetScreen(app: ShokzApp, actions: Actions) {
    val files = app.files
    val tree by app.folderUri.collectAsState()
    val done = remember { app.queue.items.map { list -> list.count { it.stage == Stage.Complete } }.distinctUntilChanged() }
    val copied by done.collectAsState(0)
    val context = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Entry?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    // Read again when something was copied, and when the page is shown.
    LaunchedEffect(tree, copied) { files.refresh() }
    val entries = files.entries.items.orEmpty()
    val selected = files.selection
    val available = files.device?.available == true

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selected.isNotEmpty()) {
                TopAppBar(
                    navigationIcon = { IconButton({ selected.clear() }) { Icon(Icons.Default.Close, "Cancel selection") } },
                    title = { Text("${selected.size} selected") },
                    actions = {
                        if (selected.size == 1) {
                            TextButton({ renaming = entries.firstOrNull { it.name == selected[0] } }) { Text("Rename") }
                        }
                        TextButton({ moving = true }) { Text("Move") }
                        IconButton({ deleting = true }) { Icon(Icons.Default.Delete, "Delete") }
                        OverflowMenu(listOf(MenuItem("Select all") {
                            selected.clear()
                            selected.addAll(entries.map { it.name })
                        }))
                    },
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        if (files.path != null) {
                            IconButton({ files.up() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                        } else {
                            Logo()
                        }
                    },
                    title = { Title(files.path ?: "Headset", files.device?.title.orEmpty()) },
                    actions = {
                        if (available && files.path == null) {
                            Action(R.drawable.ic_new_folder, "New folder") { creating = true }
                        }
                        OverflowMenu(
                            listOfNotNull(
                                MenuItem("Choose headset folder", onClick = actions.chooseFolder),
                                MenuItem("Refresh", onClick = files::refresh),
                                if (files.interrupted > 0) {
                                    MenuItem("Resume interrupted copies (${files.interrupted})", onClick = files::resume)
                                } else {
                                    null
                                },
                            ))
                        IconButton(actions.settings) { Icon(Icons.Default.Settings, "Settings") }
                    },
                )
            }
            val device = files.device
            if (device == null || !device.available) {
                Column(Modifier.tourTarget("device")) {
                    Hint(
                        "Plug your Shokz into the phone in USB mode, then choose it in the file picker.\n" +
                            "Select the root of the headset and tap “Use this folder”.",
                        "Choose headset",
                        actions.chooseFolder,
                    )
                }
                return@Column
            }
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp).tourTarget("device")) {
                Column(Modifier.padding(12.dp)) {
                    Text(device.title, style = MaterialTheme.typography.titleSmall)
                    if (device.free != null && device.total != null && device.total > 0) {
                        LinearProgressIndicator(
                            { 1f - device.free.toFloat() / device.total }, Modifier.fillMaxWidth().padding(vertical = 8.dp))
                        Text(
                            "${Formatter.formatShortFileSize(context, device.free)} free of " +
                                Formatter.formatShortFileSize(context, device.total),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (!device.removable) {
                        Text("This folder is not on removable storage.", color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (files.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ListStatus(files.entries, "No MP3 here yet", files::refresh)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 88.dp)) {
                items(entries, key = { it.name }) { entry ->
                    val marked = entry.name in selected
                    fun mark() {
                        if (!selected.remove(entry.name)) selected.add(entry.name)
                    }
                    Line(
                        if (entry.isFolder) entry.name else entry.name.removeSuffix(".mp3"),
                        if (entry.isFolder) "Folder" else Formatter.formatShortFileSize(context, entry.size),
                        Modifier.background(
                            if (marked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                        onClick = { if (selected.isEmpty() && entry.isFolder) files.open(entry.name) else mark() },
                        leading = {
                            if (entry.isFolder) {
                                IconButton({ files.open(entry.name) }) { Glyph(R.drawable.ic_folder, "Open folder") }
                            } else {
                                PlayButton(app, files.playable(entry.name))
                            }
                        },
                    ) {
                        Checkbox(marked, { mark() })
                    }
                }
            }
        }
        if (available && selected.isEmpty()) {
            ExtendedFloatingActionButton(
                onClick = { actions.importFiles(files.path) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).tourTarget("addmp3"),
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Add MP3") },
            )
        }
    }

    if (creating) {
        NameDialog("New folder", "", "Create", { creating = false }) {
            creating = false
            files.newFolder(it)
        }
    }
    renaming?.let { entry ->
        NameDialog("Rename", entry.name.removeSuffix(".mp3"), "Rename", { renaming = null }) {
            renaming = null
            files.rename(entry, it)
        }
    }
    if (deleting) {
        val folders = entries.count { it.name in selected && it.isFolder }
        ConfirmDialog(
            "Delete ${selected.size} item(s)?",
            selected.take(5).joinToString("\n") + (if (selected.size > 5) "\n…" else "") +
                (if (folders > 0) "\n\nFolders are deleted with everything inside." else "") +
                "\n\nThis cannot be undone.",
            "Delete",
            { deleting = false },
        ) {
            deleting = false
            files.delete(selected.toList())
        }
    }
    if (moving) {
        var folders by remember { mutableStateOf<List<String>>(emptyList()) }
        LaunchedEffect(Unit) { folders = runCatching { app.deviceFolders() }.getOrDefault(emptyList()) }
        AlertDialog(
            onDismissRequest = { moving = false },
            title = { Text("Move to") },
            text = {
                LazyColumn {
                    val targets =
                        (listOfNotNull("Headset root".takeIf { files.path != null }) +
                            folders.filter { it != files.path && it !in selected })
                    items(targets) { name ->
                        Text(
                            name,
                            Modifier.fillMaxWidth().clickable {
                                moving = false
                                files.move(selected.toList(), name.takeUnless { it == "Headset root" && files.path != null })
                            }.padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ moving = false }) { Text("Cancel") } },
        )
    }
}
