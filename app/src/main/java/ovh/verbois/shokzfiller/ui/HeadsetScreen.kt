package ovh.verbois.shokzfiller.ui

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.device.Entry
import ovh.verbois.shokzfiller.queue.Stage

@Composable
fun HeadsetScreen(app: ShokzApp, actions: Actions) {
    val files = app.files
    val tree by app.folderUri.collectAsState()
    val done = remember { app.queue.items.map { list -> list.count { it.stage == Stage.Complete && !it.historical } }.distinctUntilChanged() }
    val copied by done.collectAsState(0)
    val context = LocalContext.current
    val resources = LocalResources.current
    val headsetRoot = resources.getString(R.string.headset_root)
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
                    navigationIcon = { IconButton({ selected.clear() }) { Icon(Icons.Default.Close, resources.getString(R.string.cancel_selection)) } },
                    title = { Text(resources.getString(R.string.selected_count, selected.size)) },
                    actions = {
                        if (selected.size == 1) {
                            TextButton({ renaming = entries.firstOrNull { it.name == selected[0] } }) { Text(resources.getString(R.string.rename)) }
                        }
                        TextButton({ moving = true }) { Text(resources.getString(R.string.move)) }
                        IconButton({ deleting = true }) { Icon(Icons.Default.Delete, resources.getString(R.string.delete)) }
                        OverflowMenu(listOf(MenuItem(resources.getString(R.string.select_all)) {
                            selected.clear()
                            selected.addAll(entries.map { it.name })
                        }))
                    },
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        if (files.path != null) {
                            IconButton({ files.up() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, resources.getString(R.string.back)) }
                        } else {
                            Logo()
                        }
                    },
                    title = { Title(files.path ?: resources.getString(R.string.headset), files.device?.title.orEmpty()) },
                    actions = {
                        if (available && files.path == null) {
                            Action(R.drawable.ic_new_folder, resources.getString(R.string.new_folder)) { creating = true }
                        }
                        OverflowMenu(
                            listOfNotNull(
                                MenuItem(resources.getString(R.string.choose_headset_folder), onClick = actions.chooseFolder),
                                MenuItem(resources.getString(R.string.refresh), onClick = files::refresh),
                                if (files.interrupted > 0) {
                                    MenuItem(resources.getString(R.string.resume_interrupted_copies, files.interrupted), onClick = files::resume)
                                } else {
                                    null
                                },
                            ))
                        IconButton(actions.settings) { Icon(Icons.Default.Settings, resources.getString(R.string.settings)) }
                    },
                )
            }
            val device = files.device
            if (device == null || !device.available) {
                Column(Modifier.tourTarget("device")) {
                    Hint(
                        resources.getString(R.string.plug_your_shokz_into_the_phone_in),
                        resources.getString(R.string.choose_headset),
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
                            resources.getString(R.string.free_space, Formatter.formatShortFileSize(context, device.free),
                                Formatter.formatShortFileSize(context, device.total)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (!device.removable) {
                        Text(resources.getString(R.string.this_folder_is_not_on_removable_storage), color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (files.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ListStatus(files.entries, resources.getString(R.string.no_mp3_here_yet), files::refresh)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 88.dp)) {
                items(entries, key = { it.name }) { entry ->
                    val marked = entry.name in selected
                    fun mark() {
                        if (!selected.remove(entry.name)) selected.add(entry.name)
                    }
                    Line(
                        if (entry.isFolder) entry.name else entry.name.removeSuffix(".mp3"),
                        if (entry.isFolder) resources.getString(R.string.folder) else Formatter.formatShortFileSize(context, entry.size),
                        Modifier.background(
                            if (marked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                        onClick = { if (selected.isEmpty() && entry.isFolder) files.open(entry.name) else mark() },
                        leading = {
                            if (entry.isFolder) {
                                IconButton({ files.open(entry.name) }) { Glyph(R.drawable.ic_folder, resources.getString(R.string.open_folder)) }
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
                text = { Text(resources.getString(R.string.add_mp3)) },
            )
        }
    }

    if (creating) {
        NameDialog(resources.getString(R.string.new_folder), "", resources.getString(R.string.create), { creating = false }) {
            creating = false
            files.newFolder(it)
        }
    }
    renaming?.let { entry ->
        NameDialog(resources.getString(R.string.rename), entry.name.removeSuffix(".mp3"), resources.getString(R.string.rename), { renaming = null }) {
            renaming = null
            files.rename(entry, it)
        }
    }
    if (deleting) {
        val folders = entries.count { it.name in selected && it.isFolder }
        ConfirmDialog(
            resources.getString(R.string.delete_items_count, selected.size),
            selected.take(5).joinToString("\n") + (if (selected.size > 5) "\n…" else "") +
                (if (folders > 0) "\n\n" + resources.getString(R.string.delete_folders_warning) else "") +
                "\n\n" + resources.getString(R.string.delete_permanent_warning),
            resources.getString(R.string.delete),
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
            title = { Text(resources.getString(R.string.move_to)) },
            text = {
                LazyColumn {
                    if (files.path != null) {
                        item {
                            Text(headsetRoot, Modifier.fillMaxWidth().clickable {
                                moving = false
                                files.move(selected.toList(), null)
                            }.padding(vertical = 12.dp))
                        }
                    }
                    items(folders.filter { it != files.path && it !in selected }) { name ->
                        Text(
                            name,
                            Modifier.fillMaxWidth().clickable {
                                moving = false
                                files.move(selected.toList(), name)
                            }.padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ moving = false }) { Text(resources.getString(R.string.cancel)) } },
        )
    }
}
