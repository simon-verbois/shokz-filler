package ovh.verbois.shokzfiller.ui

import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.Animatable
import dev.chrisbanes.haze.glass.hazeGlassContainer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.clickable
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import dev.chrisbanes.haze.rememberHazeState
import ovh.verbois.shokzfiller.data.songCover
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
/** Pixels scrolled one way before the navigation folds or unfolds. */
private const val FOLD_AFTER = 60f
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

        val haze = rememberHazeState()
        CompositionLocalProvider(LocalTourTargets provides targets, LocalHaze provides haze) {
            Surface(Modifier.fillMaxSize()) {
                Box {
                    if (settings) {
                        SettingsScreen(app, actions) { settings = false }
                    } else {
                        Home(app, actions, page, tour >= 0, { page = it }, { sending = true }, { reviewing = true })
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
    touring: Boolean,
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
        Text(text, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

    val density = LocalDensity.current
    var bars by remember { mutableStateOf(0) }
    // Scrolling down folds the navigation away, scrolling back up brings it out again.
    var folded by remember(page) { mutableStateOf(false) }
    val folding =
        remember(page) {
            object : NestedScrollConnection {
                var travel = 0f

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (consumed.y * travel < 0) travel = 0f
                    travel += consumed.y
                    if (travel < -FOLD_AFTER) folded = true else if (travel > FOLD_AFTER) folded = false
                    return Offset.Zero
                }
            }
        }
    val compact = folded && !wide && !touring
    val current = items.indexOfFirst { it.first == page }.coerceAtLeast(0)
    val slide by lensPosition(current)

    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (wide) {
            // Only as tall as its entries: a full-height rail is mostly empty glass.
            GlassBox(
                Modifier.align(Alignment.CenterVertically)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
                    .padding(start = 10.dp),
                RoundedCornerShape(32.dp),
            ) {
                Column(
                    Modifier.width(112.dp).padding(6.dp).tourTarget("navigation"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items.forEach { (target, drawable, text) ->
                        Destination(
                            page == target, { onPage(target) }, { icon(target, drawable) }, { label(text) },
                            Modifier.fillMaxWidth().background(if (page == target) Color(0x2EFFFFFF) else Color.Transparent, capsule))
                    }
                }
            }
        }
        // Beside the rail, nothing else keeps the content clear of the system bars at the end.
        val insets =
            if (wide) {
                Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
            } else {
                Modifier
            }
        Box(Modifier.weight(1f).fillMaxHeight().then(insets)) {
            Box(Modifier.fillMaxHeight().readable().nestedScroll(folding)) {
                CompositionLocalProvider(LocalBottomBars provides with(density) { bars.toDp() }) {
                    when (page) {
                        Page.Books -> BooksScreen(app, actions)
                        Page.Headset -> HeadsetScreen(app, actions)
                        Page.Transfers -> TransfersScreen(app, actions)
                        else -> MusicScreen(app, actions)
                    }
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).readable()
                    // The lists keep the room of the unfolded bars, so folding never makes them jump.
                    .onSizeChanged { if (!compact) bars = it.height }
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    // Bubbles closer than this join like drops; at rest they stay just apart.
                    .hazeGlassContainer(mergeDistance = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val songs = app.browser.selection.size
                Bubble(page == Page.Music && songs > 0) {
                    SelectionBar(stringResource(R.string.send_to_shokz_count, songs), send) { app.browser.selection.clear() }
                }
                val books = app.books.selection.size
                Bubble(page == Page.Books && books > 0) {
                    SelectionBar(
                        if (app.books.sending) stringResource(R.string.preparing) else stringResource(R.string.send_to_shokz_count, books),
                        review) { app.books.selection.clear() }
                }
                Message(app)
                Row(verticalAlignment = Alignment.Bottom) {
                    AnimatedVisibility(compact) {
                        GlassBox(Modifier.padding(end = 8.dp).size(60.dp)) {
                            Box(
                                Modifier.clickable(onClickLabel = items[current].third) { folded = false },
                                contentAlignment = Alignment.Center,
                            ) {
                                icon(page, items[current].second)
                            }
                        }
                    }
                    Box(Modifier.weight(1f)) { PlayerBar(app) }
                }
                Bubble(!wide && !compact) {
                    GlassBox(Modifier.fillMaxWidth().tourTarget("navigation")) {
                        LensRow(
                            items.size,
                            { slide },
                            Modifier.padding(5.dp),
                            onDrag = { onPage(items[it].first) },
                        ) { i, placed ->
                            val (target, drawable, text) = items[i]
                            Destination(page == target, { onPage(target) }, { icon(target, drawable) }, { label(text) }, placed.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** A floating piece that grows out of its neighbours and shrinks back into them. */
@Composable
private fun ColumnScope.Bubble(visible: Boolean, content: @Composable () -> Unit) =
    AnimatedVisibility(
        visible,
        enter = fadeIn() + expandVertically(spring(dampingRatio = 0.7f, stiffness = 400f)),
        exit = fadeOut() + shrinkVertically(),
    ) { content() }

/** One entry of the floating navigation. */
@Composable
private fun Destination(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) =
    CompositionLocalProvider(
        LocalContentColor provides
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier.clip(capsule).selectable(selected, role = Role.Tab, onClick = onClick).padding(vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            icon()
            label()
        }
    }

@Composable
private fun SelectionBar(label: String, onSend: () -> Unit, onClear: () -> Unit) {
    // The clear button starts inside the send button and pulls away from it, like a drop.
    val apart = remember { Animatable(0f) }
    LaunchedEffect(Unit) { apart.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 120f)) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        GlassBox(Modifier.weight(1f), tint = Color(0x7319B8B8)) {
            TextButton(onSend, Modifier.height(52.dp)) { Text(label, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        }
        GlassBox(Modifier.offset { IntOffset((-(1 - apart.value) * 62.dp.toPx()).roundToInt(), 0) }.size(52.dp)) {
            IconButton(onClear) { Icon(Icons.Default.Close, stringResource(R.string.clear)) }
        }
    }
}

@Composable
fun PlayerBar(app: ShokzApp) {
    val state by app.player.state.collectAsState()
    val id = state.id ?: return
    val cover =
        when {
            id.startsWith("song:") -> songCover(id.removePrefix("song:"))
            id.startsWith("book:") -> bookCover(app, id.removePrefix("book:"))
            else -> null
        }
    GlassBox(Modifier.fillMaxWidth(), RoundedCornerShape(28.dp)) {
        Column(Modifier.fillMaxWidth().padding(start = 10.dp, top = 4.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(app, cover, size = 40.dp, shape = androidx.compose.foundation.shape.CircleShape)
                Text(
                    state.error.ifEmpty { state.title },
                    Modifier.weight(1f).padding(horizontal = 10.dp),
                    fontWeight = FontWeight.Bold,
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
    GlassBox(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp)) {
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
    GlassAlertDialog(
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
