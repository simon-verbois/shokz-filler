package ovh.verbois.shokzfiller.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import ovh.verbois.shokzfiller.data.Cover
import ovh.verbois.shokzfiller.data.songCover
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.core.Track
import ovh.verbois.shokzfiller.search.Regions

@Composable
fun MusicScreen(app: ShokzApp, actions: Actions) {
    val browser = app.browser
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val cookies by app.youtubeCookies.collectAsState()
    val config by app.settings.config.collectAsState()
    var filtering by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { browser.start() }
    // Another region was saved in Settings.
    LaunchedEffect(config.region) {
        if (config.region.isNotEmpty() && browser.region.isNotEmpty() && browser.region != config.region) {
            browser.loadTop(world = false)
        }
    }
    val detail = browser.details.lastOrNull()
    val menu =
        Sort.entries.map { sort -> MenuItem(stringResource(sort.label), checked = browser.sort == sort) { browser.sort = sort } } +
            MenuItem(stringResource(R.string.filter_this_list), checked = filtering, separated = true) {
                filtering = !filtering
                if (!filtering) browser.filter = ""
            }

    val filterField: @Composable () -> Unit = {
        if (filtering) {
            GlassBox(Modifier.fillMaxWidth(), RoundedCornerShape(28.dp)) {
                TextField(
                    browser.filter,
                    { browser.filter = it },
                    Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.filter_by_title_artist_or_album), maxLines = 1) },
                    singleLine = true,
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    trailingIcon = {
                        IconButton({
                            browser.filter = ""
                            filtering = false
                        }) { Icon(Icons.Default.Close, stringResource(R.string.close_filter)) }
                    },
                )
            }
        }
    }
    // Going back finds the tab and the scroll position as they were left.
    val levels = rememberSaveableStateHolder()
    val depth = browser.details.size
    var deepest by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(depth, browser.searching) {
        for (closed in depth + 1..deepest) levels.removeState("detail $closed")
        deepest = depth
        if (!browser.searching) levels.removeState("search")
    }
    levels.SaveableStateProvider(if (detail != null) "detail $depth" else if (browser.searching) "search" else "home") {
        when {
            detail != null ->
                GlassPage({
                    GlassTopBar(
                        title = { Title(detail.title, if (detail.playlist != null) stringResource(R.string.playlist) else stringResource(R.string.artist)) },
                        navigation = { IconButton({ browser.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                    ) {
                        IconButton({
                            detail.listing.items?.let {
                                browser.add(it)
                                if (detail.playlist != null) browser.suggested = detail.title
                            }
                        }) { Icon(Icons.Default.Add, stringResource(R.string.add_all_to_the_send_list)) }
                        OverflowMenu(menu, stringResource(R.string.sort_and_filter), R.drawable.ic_sort)
                    }
                    filterField()
                }) {
                    Tracks(app, detail.listing, stringResource(R.string.no_song_here)) { browser.refresh(detail) }
                }
            browser.searching -> {
                val titles = listOf(stringResource(R.string.songs), stringResource(R.string.playlists))
                val pager = rememberPagerState { titles.size }
                GlassPage({
                    SearchBar(browser.query, stringResource(R.string.songs_artists_or_playlists), { browser.query = it }, browser::search) {
                        browser.closeSearch()
                    }
                    filterField()
                }, tabs = { PagerTabs(pager, titles, fixed = true) }) {
                    HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                        if (page == 0) {
                            if (browser.songs.items == null && !browser.songs.loading && browser.songs.error.isEmpty()) {
                                Box(Modifier.fillMaxSize().padding(LocalListPadding.current)) {
                                    Hint(stringResource(R.string.type_a_title_or_an_artist_then))
                                }
                            } else {
                                Tracks(app, browser.songs, stringResource(R.string.no_results_found_try_a_different_song), browser::search)
                            }
                        } else {
                            Playlists(app, browser.found, stringResource(R.string.no_playlist_found), browser::search)
                        }
                    }
                }
            }
            else -> {
                val country = when (val region = browser.region) {
                    "" -> ""
                    Regions.GLOBAL -> stringResource(R.string.global)
                    else -> Regions.name(region, locale)
                }
                val titles =
                    listOf(if (country.isEmpty()) stringResource(R.string.top_100) else stringResource(R.string.top_100_2, country), stringResource(R.string.top_100_world), stringResource(R.string.my_playlists))
                val pager = rememberPagerState { titles.size }
                GlassPage({
                    GlassTopBar(title = { BarTitle(stringResource(R.string.yt_music)) }) {
                        IconButton({ browser.searching = true }, Modifier.tourTarget("search")) {
                            Icon(Icons.Default.Search, stringResource(R.string.search))
                        }
                        OverflowMenu(menu, stringResource(R.string.sort_and_filter), R.drawable.ic_sort)
                        IconButton(actions.settings, Modifier.tourTarget("settings")) {
                            Icon(Icons.Default.Settings, stringResource(R.string.settings))
                        }
                    }
                    filterField()
                }, tabs = {
                    PagerTabs(pager, titles, Modifier.tourTarget("tabs"), fixed = true) {
                        if (it < 2) browser.loadTop(world = it == 1, force = true) else browser.loadLibrary()
                    }
                }) {
                    HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                        when (page) {
                            0 -> Tracks(app, browser.local, stringResource(R.string.the_chart_is_empty)) { browser.loadTop(world = false, force = true) }
                            1 -> {
                                LaunchedEffect(Unit) {
                                    if (browser.world.items == null && !browser.world.loading && browser.world.error.isEmpty()) {
                                        browser.loadTop(world = true)
                                    }
                                }
                                Tracks(app, browser.world, stringResource(R.string.the_chart_is_empty)) { browser.loadTop(world = true, force = true) }
                            }
                            else ->
                                if (cookies == null) {
                                    Box(Modifier.fillMaxSize().padding(LocalListPadding.current)) {
                                        Hint(stringResource(R.string.connect_youtube_music_to_see_your_playlists), stringResource(R.string.connect_youtube_music)) {
                                            actions.signIn()
                                        }
                                    }
                                } else {
                                    Playlists(app, browser.library, stringResource(R.string.no_playlist_in_this_account), browser::loadLibrary)
                                }
                        }
                    }
                }
            }
        }
    }
}

/** The tabs of a pager; tapping the current one again refreshes it. */
@Composable
private fun PagerTabs(
    pager: PagerState,
    titles: List<String>,
    modifier: Modifier = Modifier,
    fixed: Boolean = false,
    reselected: (Int) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val retreat = LocalBarRetreat.current
    LaunchedEffect(pager.currentPage) { retreat?.show() }
    // Picked in the bar, the lens goes there on its own spring, as in the bottom navigation; under a
    // finger swiping the pages, it follows them, and leaves from there when they are let go.
    val lens = remember { Animatable(pager.currentPage.toFloat()) }
    val swiped by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(swiped, pager.targetPage) {
        if (swiped) {
            snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect { lens.snapTo(it) }
        } else {
            lens.animateTo(pager.targetPage.toFloat(), LENS_SPRING)
        }
    }
    GlassTabs(titles, pager.targetPage, modifier, lens, fixed) {
        if (pager.targetPage == it) reselected(it) else scope.launch { pager.animateScrollToPage(it, animationSpec = PAGE_SLIDE) }
    }
}

@Composable
private fun Tracks(app: ShokzApp, listing: Listing<Track>, empty: String, retry: () -> Unit) {
    val sort = app.browser.sort
    val filter = app.browser.filter
    val tracks = remember(listing.items, sort, filter) { listing.items.orEmpty().distinctBy { it.videoId }.sortedFor(sort, filter) }
    GlassList(listing, empty, retry) {
        items(tracks, key = { it.videoId }) { track -> TrackLine(app, track) }
    }
}

@Composable
private fun TrackLine(app: ShokzApp, track: Track) {
    val browser = app.browser
    val selected = browser.selected(track)
    Line(
        track.title,
        listOf(track.artist, track.duration).filter { it.isNotEmpty() }.joinToString(" · "),
        if (selected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)) else Modifier,
        leading = { CoverButton(app, songCover(track.videoId), browser.playable(track)) },
        onSubtitle = track.artists.firstOrNull()?.let { artist -> { browser.openArtist(artist) } },
    ) {
        IconButton({ browser.toggle(track) }) {
            Icon(
                if (selected) Icons.Default.Check else Icons.Default.Add,
                if (selected) stringResource(R.string.remove_from_the_send_list) else stringResource(R.string.add_to_the_send_list),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun Playlists(
    app: ShokzApp,
    listing: Listing<ovh.verbois.shokzfiller.search.Playlist>,
    empty: String,
    retry: () -> Unit,
) {
    val browser = app.browser
    GlassList(listing, empty, retry) {
        items(listing.items.orEmpty().distinctBy { it.id }, key = { it.id }) { playlist ->
            Line(
                playlist.title,
                playlist.count,
                onClick = { browser.open(playlist) },
                leading = {
                    val art = playlist.art.takeIf { it.startsWith("https://") }
                    Artwork(app, art?.let { Cover("playlist:$it", it) }) {
                        if (art == null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.open))
                    }
                },
            ) {
                if (browser.expanding(playlist.id)) {
                    CircularProgressIndicator(Modifier.padding(12.dp))
                } else {
                    IconButton({ browser.add(playlist) }) {
                        Icon(Icons.Default.Add, stringResource(R.string.add_the_whole_playlist), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
