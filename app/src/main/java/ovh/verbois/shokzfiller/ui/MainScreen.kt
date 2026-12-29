package ovh.verbois.shokzfiller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.update.UpdateStage

private const val TOUR_SEEN = "guidedTourSeen"
private const val OFFERED = "updateOffered"

@Composable
fun MainScreen(app: ShokzApp, build: (settings: () -> Unit, tour: () -> Unit, sent: () -> Unit) -> Actions) =
    ShokzTheme {
        var page by rememberSaveable { mutableStateOf(Page.Music) }
        var settings by rememberSaveable { mutableStateOf(false) }
        // -1 when the tour is closed; [before] is where to come back.
        var tour by rememberSaveable { mutableStateOf(if (app.settings.flag(TOUR_SEEN)) -1 else 0) }
        var before by rememberSaveable { mutableStateOf<Page?>(null) }
        var sending by rememberSaveable { mutableStateOf(false) }
        var reviewing by rememberSaveable { mutableStateOf(false) }
        val targets = remember { TourTargets() }
        val actions =
            build(
                { settings = true },
                {
                    before = if (settings) Page.Settings else page
                    tour = 0
                },
                {
                    settings = false
                    page = Page.Transfers
                },
            )

        LaunchedEffect(tour) {
            if (tour < 0) return@LaunchedEffect
            app.settings.put(TOUR_SEEN, true)
            if (before == null) before = page
            val step = tourSteps[tour]
            settings = step.page == Page.Settings
            if (step.page != Page.Settings) {
                page = step.page
                app.browser.closeSearch()
                app.browser.details.clear()
            }
        }
        fun closeTour() {
            tour = -1
            settings = before == Page.Settings
            before?.takeIf { it != Page.Settings }?.let { page = it }
            before = null
        }

        CompositionLocalProvider(LocalTourTargets provides targets) {
            Surface(Modifier.fillMaxSize()) {
                Box {
                    if (settings) {
                        SettingsScreen(app, actions) { settings = false }
                    } else {
                        Home(app, actions, page, { page = it }, { sending = true }, { reviewing = true })
                        val deeper =
                            page == Page.Music && (app.browser.details.isNotEmpty() || app.browser.searching) ||
                                page == Page.Headset && (app.files.path != null || app.files.selection.isNotEmpty()) ||
                                page == Page.Books && app.books.searching
                        BackHandler(deeper || page != Page.Music) {
                            when {
                                page == Page.Music && app.browser.back() -> Unit
                                page == Page.Headset && app.files.selection.isNotEmpty() -> app.files.selection.clear()
                                page == Page.Headset && app.files.up() -> Unit
                                page == Page.Books && app.books.searching -> app.books.closeSearch()
                                else -> page = Page.Music
                            }
                        }
                    }
                    if (tour >= 0) TourOverlay(tour, { tour = it }, ::closeTour)
                }
            }
        }
        if (sending) SendDialog(app, actions) { sending = false }
        if (reviewing) {
            BookReview(app, { reviewing = false }) {
                reviewing = false
                if (app.folder() == null) {
                    app.books.message = app.getString(R.string.choose_the_headset_folder_first)
                } else {
                    app.books.export()
                    actions.sent()
                }
            }
        }
        if (tour < 0) UpdateOffer(app, actions)
    }

@Composable
private fun Home(
    app: ShokzApp,
    actions: Actions,
    page: Page,
    onPage: (Page) -> Unit,
    send: () -> Unit,
    review: () -> Unit,
) {
    val running = remember { app.queue.items.map { list -> list.count { it.stage.active } }.distinctUntilChanged() }
    val active by running.collectAsState(0)
    val wide = windowWidth() >= RAIL_WIDTH
    val items =
        listOf(
            Triple(Page.Music, R.drawable.ic_music, stringResource(R.string.yt_music)),
            Triple(Page.Books, R.drawable.ic_book, stringResource(R.string.audiobookshelf)),
            Triple(Page.Headset, R.drawable.ic_headset, stringResource(R.string.headset)),
            Triple(Page.Transfers, R.drawable.ic_download, stringResource(R.string.transfers)),
        )

    @Composable
    fun icon(target: Page, drawable: Int) =
        BadgedBox({ if (target == Page.Transfers && active > 0) Badge { Text("$active") } }) { Glyph(drawable, null) }

    // Small enough for "Audiobookshelf" to stay on one line.
    @Composable
    fun label(text: String) =
        Text(text, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

    Row(Modifier.fillMaxSize()) {
        if (wide) {
            NavigationRail(
                Modifier.widthIn(min = 104.dp).tourTarget("navigation"),
                containerColor = NavigationBarDefaults.containerColor,
            ) {
                items.forEach { (target, drawable, text) ->
                    NavigationRailItem(page == target, { onPage(target) }, { icon(target, drawable) }, label = { label(text) })
                }
            }
        }
        // Beside the rail, nothing else keeps the content clear of the system bars below and at the end.
        val insets =
            if (wide) {
                Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.End))
            } else {
                Modifier
            }
        Scaffold(
            Modifier.weight(1f).then(insets),
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                Column {
                    Column(Modifier.readable()) {
                        val songs = app.browser.selection.size
                        if (page == Page.Music && songs > 0) {
                            SelectionBar(stringResource(R.string.send_to_shokz_count, songs), send) { app.browser.selection.clear() }
                        }
                        val books = app.books.selection.size
                        if (page == Page.Books && books > 0) {
                            SelectionBar(
                                if (app.books.sending) stringResource(R.string.preparing) else stringResource(R.string.send_to_shokz_count, books),
                                review) { app.books.selection.clear() }
                        }
                        PlayerBar(app)
                        Message(app)
                    }
                    if (!wide) {
                        NavigationBar(Modifier.tourTarget("navigation")) {
                            items.forEach { (target, drawable, text) ->
                                NavigationBarItem(
                                    selected = page == target,
                                    onClick = { onPage(target) },
                                    icon = { icon(target, drawable) },
                                    label = { label(text) },
                                )
                            }
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
                Box(Modifier.fillMaxHeight().readable()) {
                    when (page) {
                        Page.Books -> BooksScreen(app, actions)
                        Page.Headset -> HeadsetScreen(app, actions)
                        Page.Transfers -> TransfersScreen(app, actions)
                        else -> MusicScreen(app, actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(label: String, onSend: () -> Unit, onClear: () -> Unit) =
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onSend, Modifier.weight(1f)) { Text(label) }
            TextButton(onClear) { Text(stringResource(R.string.clear)) }
        }
    }

@Composable
fun PlayerBar(app: ShokzApp) {
    val state by app.player.state.collectAsState()
    if (state.id == null) return
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.error.ifEmpty { state.title },
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (state.error.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
                if (state.loading == null && state.error.isEmpty()) {
                    Action(if (state.playing) R.drawable.ic_pause else R.drawable.ic_play, if (state.playing) stringResource(R.string.pause) else stringResource(R.string.play)) {
                        app.player.pauseOrResume()
                    }
                }
                Action(R.drawable.ic_stop, stringResource(R.string.stop)) { app.player.stop() }
            }
            val loading = state.loading
            if (loading != null) {
                LinearProgressIndicator({ loading }, Modifier.fillMaxWidth().padding(end = 16.dp, bottom = 8.dp))
            } else if (state.error.isEmpty() && state.duration > 0) {
                var dragged by remember { mutableStateOf<Float?>(null) }
                Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(time(dragged?.toInt() ?: state.position), style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = dragged ?: state.position.toFloat(),
                        onValueChange = { dragged = it },
                        onValueChangeFinished = {
                            dragged?.let { app.player.seek(it.toInt()) }
                            dragged = null
                        },
                        valueRange = 0f..state.duration.toFloat(),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(time(state.duration), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun time(milliseconds: Int): String {
    val seconds = milliseconds / 1000
    val rest = "%02d".format(seconds % 60)
    return if (seconds < 3600) "${seconds / 60}:$rest" else "%d:%02d:%s".format(seconds / 3600, seconds / 60 % 60, rest)
}

/** Messages appear inside the window, above the navigation. */
@Composable
private fun Message(app: ShokzApp) {
    val message = app.browser.message.ifEmpty { app.books.message.ifEmpty { app.files.message } }
    if (message.isEmpty()) return
    fun clear() {
        app.browser.message = ""
        app.books.message = ""
        app.files.message = ""
    }
    LaunchedEffect(message) {
        kotlinx.coroutines.delay(6000)
        clear()
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f))
            IconButton(::clear) { Icon(Icons.Default.Close, stringResource(R.string.dismiss)) }
        }
    }
}

/** At launch, a new version is offered once; Settings keeps it available afterwards. */
@Composable
private fun UpdateOffer(app: ShokzApp, actions: Actions) {
    val state by app.updates.state.collectAsState()
    var dismissed by rememberSaveable { mutableStateOf(false) }
    var accepted by rememberSaveable { mutableStateOf(false) }
    val release = state.release ?: return
    if (dismissed || !release.installable) return
    if (!accepted && (state.stage != UpdateStage.Available || app.settings.value(OFFERED) == release.version)) return
    fun close() {
        app.settings.put(OFFERED, release.version)
        dismissed = true
    }
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(stringResource(R.string.update_available)) },
        text = { Column { UpdateStatus(app, Actions(actions.chooseFolder, actions.importFiles, actions.signIn, actions.settings, actions.tour, actions.sent) {
            accepted = true
            actions.install()
        }) } },
        confirmButton = {},
        dismissButton = { TextButton(::close) { Text(stringResource(R.string.later)) } },
    )
}
