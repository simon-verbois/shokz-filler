package ovh.verbois.shokzfiller.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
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
        // Each page finds its tab and scroll position again after another page or the settings.
        val pages = rememberSaveableStateHolder()
        val touring = tour >= 0
        val targets = remember(touring) { if (touring) TourTargets() else null }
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
                        Home(app, actions, pages, page, { page = it }, { sending = true }, { reviewing = true })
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
    pages: SaveableStateHolder,
    page: Page,
    onPage: (Page) -> Unit,
    send: () -> Unit,
    review: () -> Unit,
) {
    val running = remember { app.queue.items.map { list -> list.count { it.stage.active } }.distinctUntilChanged() }
    val active by running.collectAsState(0)
    val wide = windowWidth() >= RAIL_WIDTH
    val dockRefraction = rememberRefraction(!wide)
    val items =
        listOf(
            Triple(Page.Music, R.drawable.ic_music, stringResource(R.string.yt_music)),
            Triple(Page.Books, R.drawable.ic_book, stringResource(R.string.audiobookshelf)),
            Triple(Page.Headset, R.drawable.ic_headset, stringResource(R.string.headset)),
            Triple(Page.Transfers, R.drawable.ic_download, stringResource(R.string.transfers)),
        )

    @Composable
    fun icon(target: Page, drawable: Int) =
        BadgedBox({ if (target == Page.Transfers && active > 0) Badge { Text("$active") } }) {
            Glyph(drawable, null, if (wide) Modifier else Modifier.size(20.dp))
        }

    // Small enough for "Audiobookshelf" to stay on one line.
    @Composable
    fun label(text: String) =
        Text(
            text,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = MaterialTheme.typography.labelSmall.fontSize, stepSize = 0.5.sp),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp, fontWeight = FontWeight.Bold),
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

    val density = LocalDensity.current
    var bars by remember { mutableStateOf(0) }
    val current = items.indexOfFirst { it.first == page }.coerceAtLeast(0)
    val lens = rememberLens(current)

    Row(Modifier.fillMaxSize().then(if (wide) Modifier.ambient() else Modifier)) {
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
            Box(Modifier.fillMaxHeight().readable().then(dockRefraction?.behind ?: Modifier)) {
                CompositionLocalProvider(LocalBottomBars provides with(density) { bars.toDp() }) {
                    // Beside the rail, whose lens does not slide, pages replace each other.
                    PageSlide(current, items.size, slide = !wide, lens, { onPage(items[it].first) }, Modifier.fillMaxSize()) { i ->
                        val shown = items[i].first
                        pages.SaveableStateProvider(shown.name) {
                            when (shown) {
                                Page.Books -> BooksScreen(app, actions)
                                Page.Headset -> HeadsetScreen(app, actions)
                                Page.Transfers -> TransfersScreen(app, actions)
                                else -> MusicScreen(app, actions)
                            }
                        }
                    }
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).readable()
                    .onSizeChanged { bars = it.height }
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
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
                PlayerBar(app)
                if (!wide) {
                    CompositionLocalProvider(LocalRefraction provides dockRefraction) {
                        GlassBox(Modifier.fillMaxWidth().tourTarget("navigation"), still = true) {
                            LensRow(items.size, current, lens, Modifier.padding(3.dp), onDrop = { onPage(items[it].first) }) { i, placed ->
                                val (target, drawable, text) = items[i]
                                Destination(
                                    page == target, { onPage(target) }, { icon(target, drawable) }, { label(text) },
                                    placed.weight(1f), verticalPadding = 3.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Animate the surface without changing its layout size on each frame. */
@Composable
private fun Bubble(visible: Boolean, content: @Composable () -> Unit) =
    AnimatedVisibility(
        visible,
        enter = scaleIn(spring(dampingRatio = 0.8f, stiffness = 450f), initialScale = 0.85f),
        exit = scaleOut(targetScale = 0.85f) + fadeOut(),
    ) { content() }

/** One entry of the floating navigation. */
@Composable
private fun Destination(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 9.dp,
) =
    CompositionLocalProvider(
        LocalContentColor provides
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier.heightIn(min = 48.dp).clip(capsule)
                .selectable(selected, role = Role.Tab, onClick = onClick)
                .padding(vertical = verticalPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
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
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        GlassBox(Modifier.weight(1f), tint = ACCENT_GLASS) {
            TextButton(onSend, Modifier.height(48.dp)) { Text(label, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        }
        GlassBox(Modifier.graphicsLayer { translationX = -(1 - apart.value) * 56.dp.toPx() }.size(48.dp)) {
            IconButton(onClear) { Icon(Icons.Default.Close, stringResource(R.string.clear)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerBar(app: ShokzApp) {
    val state by app.player.state.collectAsState()
    val id = state.id ?: return
    val cover = playerCover(app, id)
    val progressHeight = with(LocalDensity.current) {
        MaterialTheme.typography.labelSmall.lineHeight.toDp().coerceAtLeast(24.dp)
    }
    val loading = state.loading
    val canPlay = loading == null && state.error.isEmpty()
    val showTimeline = canPlay && state.duration > 0
    GlassBox(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(app, cover, size = 32.dp, shape = androidx.compose.foundation.shape.CircleShape)
            Column(Modifier.weight(1f).padding(start = 8.dp, top = 2.dp, bottom = 2.dp)) {
                Text(
                    state.error.ifEmpty { listOf(state.title, state.artist).filter { it.isNotEmpty() }.joinToString(" — ") },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (state.error.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
                // Loading and playback share the same space so starting audio never moves the list.
                Box(Modifier.fillMaxWidth().height(progressHeight), contentAlignment = Alignment.CenterStart) {
                    if (loading != null) {
                        LinearProgressIndicator({ loading }, Modifier.fillMaxWidth())
                    } else if (showTimeline) {
                        var dragged by remember(id) { mutableStateOf<Float?>(null) }
                        val interaction = remember { MutableInteractionSource() }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(time(dragged?.toInt() ?: state.position), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            Slider(
                                value = dragged ?: state.position.toFloat(),
                                onValueChange = { dragged = it },
                                onValueChangeFinished = {
                                    dragged?.let { app.player.seek(it.toInt()) }
                                    dragged = null
                                },
                                valueRange = 0f..state.duration.toFloat(),
                                modifier = Modifier.weight(1f).height(progressHeight).padding(horizontal = 6.dp),
                                interactionSource = interaction,
                                thumb = { SliderDefaults.Thumb(interaction, thumbSize = DpSize(4.dp, 16.dp)) },
                                track = {
                                    SliderDefaults.Track(
                                        it, Modifier.height(4.dp), drawStopIndicator = null, thumbTrackGapSize = 2.dp,
                                    )
                                },
                            )
                            Text(time(state.duration), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
            if (canPlay) {
                IconButton({ app.player.pauseOrResume() }, Modifier.size(48.dp)) {
                    if (state.playing) {
                        Glyph(R.drawable.ic_pause, stringResource(R.string.pause), Modifier.size(20.dp))
                    } else {
                        Glyph(R.drawable.ic_play, stringResource(R.string.play), Modifier.size(20.dp))
                    }
                }
            } else {
                Spacer(Modifier.width(48.dp))
            }
            IconButton({ app.player.stop() }, Modifier.size(48.dp)) {
                Glyph(R.drawable.ic_stop, stringResource(R.string.stop), Modifier.size(20.dp))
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
    val offer =
        Actions(actions.chooseFolder, actions.importFiles, actions.signIn, actions.settings, actions.tour, actions.sent) {
            accepted = true
            actions.install()
        }
    val waiting = state.stage == UpdateStage.Available || state.stage == UpdateStage.Failed
    GlassAlertDialog(
        // A tap outside must not hide a download in progress.
        onDismissRequest = { if (waiting) close() },
        title = { Text(stringResource(if (waiting) R.string.update_available else R.string.updates)) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) { UpdateStatus(app, offer, buttons = false) }
        },
        confirmButton = { UpdateButton(app, offer) },
        dismissButton = if (waiting) { { TextButton(::close) { Text(stringResource(R.string.later)) } } } else null,
    )
}
