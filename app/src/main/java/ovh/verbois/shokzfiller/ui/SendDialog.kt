package ovh.verbois.shokzfiller.ui

import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.core.Naming

/** Two steps, as on the desktop: review the order, then pick or create a folder. */
@Composable
fun SendDialog(app: ShokzApp, actions: Actions, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val browser = app.browser
    var step by rememberSaveable { mutableStateOf(0) }
    var folders by remember { mutableStateOf<List<String>?>(null) }
    // "" stands for the root of the headset.
    var chosen by rememberSaveable { mutableStateOf(Naming.sanitize(browser.suggested).takeIf { browser.suggested.isNotEmpty() }.orEmpty()) }
    var created by rememberSaveable { mutableStateOf(chosen) }
    var naming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val tree by app.folderUri.collectAsState()
    LaunchedEffect(step, tree) {
        if (step == 1) {
            folders =
                try {
                    app.deviceFolders()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.message ?: resources.getString(R.string.the_headset_is_not_available)
                    emptyList()
                }
        }
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // A window of its own: its glass refracts its own content.
        val haze = rememberHazeState()
        var bar by remember { mutableStateOf(0) }
        val density = LocalDensity.current
        CompositionLocalProvider(LocalHaze provides haze, LocalBottomBars provides with(density) { bar.toDp() }) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                GlassPage({
                    GlassTopBar(
                        title = { Title(resources.getString(R.string.send_to_shokz), resources.getString(R.string.step_of_2, step + 1)) },
                        navigation = {
                            IconButton({ if (step == 0) onDismiss() else step = 0 }) {
                                Icon(
                                    if (step == 0) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                                    if (step == 0) resources.getString(R.string.cancel) else resources.getString(R.string.back))
                            }
                        },
                    )
                    if (step == 1) {
                        GlassBox(Modifier.align(Alignment.End)) {
                            TextButton({ naming = true }) { Text(resources.getString(R.string.new_folder)) }
                        }
                    }
                }, Modifier.readable(FORM_WIDTH)) {
                    val padding = LocalListPadding.current
                if (step == 0) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                        item {
                            Text(resources.getString(R.string.they_play_in_this_order), Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        itemsIndexed(browser.selection, key = { _, track -> track.videoId }) { i, track ->
                            Line("${i + 1}. ${track.title}", track.artist, Modifier.animateItem()) {
                                IconButton({ browser.selection.add(i - 1, browser.selection.removeAt(i)) }, enabled = i > 0) {
                                    Icon(Icons.Default.KeyboardArrowUp, resources.getString(R.string.move_up))
                                }
                                IconButton(
                                    { browser.selection.add(i + 1, browser.selection.removeAt(i)) },
                                    enabled = i < browser.selection.lastIndex,
                                ) { Icon(Icons.Default.KeyboardArrowDown, resources.getString(R.string.move_down)) }
                                IconButton({ browser.selection.removeAt(i) }) { Icon(Icons.Default.Close, resources.getString(R.string.remove)) }
                            }
                        }
                    }
                } else if (app.folder() == null) {
                    Column(Modifier.padding(padding)) {
                        Hint(resources.getString(R.string.plug_your_shokz_in_usb_mode_then), resources.getString(R.string.choose_headset), actions.chooseFolder)
                    }
                } else {
                    val all =
                        (listOfNotNull(created.ifEmpty { null }.takeIf { name -> folders?.none { it.equals(name, true) } == true }) +
                            folders.orEmpty())
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                        item { FolderChoice(resources.getString(R.string.headset_root), chosen.isEmpty()) { chosen = "" } }
                        items(all) { name ->
                            val new = folders?.none { it.equals(name, true) } == true
                            FolderChoice(if (new) resources.getString(R.string.new_folder_name, name) else name, chosen.equals(name, true)) { chosen = name }
                        }
                    }
                }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).readable(FORM_WIDTH).onSizeChanged { bar = it.height }
                        .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                    val enabled = browser.selection.isNotEmpty() && !sending && (step == 0 || app.folder() != null)
                    GlassBox(Modifier.fillMaxWidth(), tint = if (enabled) Color(0x7319B8B8) else GLASS) {
                        TextButton(
                            onClick = {
                                if (step == 0) {
                                    step = 1
                                } else {
                                    sending = true
                                    scope.launch {
                                        try {
                                            app.send(browser.selection.toList(), chosen.ifEmpty { null })
                                            browser.selection.clear()
                                            browser.suggested = ""
                                            actions.sent()
                                            onDismiss()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            error = e.message ?: resources.getString(R.string.the_songs_could_not_be_sent)
                                            sending = false
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.height(52.dp),
                            enabled = enabled,
                        ) {
                            Text(
                                if (step == 0) resources.getString(R.string.next) else resources.getString(R.string.send_songs_count, browser.selection.size),
                                color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
    if (naming) {
        NameDialog(resources.getString(R.string.new_folder), "", resources.getString(R.string.create), { naming = false }) {
            created = Naming.sanitize(it)
            chosen = folders?.firstOrNull { folder -> folder.equals(created, true) } ?: created
            naming = false
        }
    }
}

@Composable
private fun FolderChoice(label: String, selected: Boolean, onClick: () -> Unit) =
    Line(label, onClick = onClick, leading = { RadioButton(selected, onClick) })
