package ovh.verbois.shokzfiller.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
    var filtering by remember { mutableStateOf(false) }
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
            MenuItem(stringResource(R.string.filter_this_list), checked = filtering) {
                filtering = !filtering
                if (!filtering) browser.filter = ""
            }

    Column(Modifier.fillMaxSize()) {
        when {
            detail != null ->
                TopAppBar(
                    navigationIcon = { IconButton({ browser.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                    title = { Title(detail.title, if (detail.playlist != null) stringResource(R.string.playlist) else stringResource(R.string.artist)) },
                    actions = {
                        IconButton({
                            detail.listing.items?.let {
                                browser.add(it)
                                if (detail.playlist != null) browser.suggested = detail.title
                            }
                        }) { Icon(Icons.Default.Add, stringResource(R.string.add_all_to_the_send_list)) }
                        OverflowMenu(menu + MenuItem(stringResource(R.string.refresh)) { browser.refresh(detail) })
                    },
                )
            browser.searching ->
                SearchBar(browser.query, stringResource(R.string.songs_artists_or_playlists), { browser.query = it }, browser::search) {
                    browser.closeSearch()
                }
            else ->
                TopAppBar(
                    navigationIcon = { Logo() },
                    title = { Text(stringResource(R.string.yt_music)) },
                    actions = {
                        IconButton({ browser.searching = true }, Modifier.tourTarget("search")) {
                            Icon(Icons.Default.Search, stringResource(R.string.search))
                        }
                        OverflowMenu(menu)
                        IconButton(actions.settings, Modifier.tourTarget("settings")) {
                            Icon(Icons.Default.Settings, stringResource(R.string.settings))
                        }
                    },
                )
        }
        if (filtering) {
            OutlinedTextField(
                browser.filter,
                { browser.filter = it },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                label = { Text(stringResource(R.string.filter_by_title_artist_or_album)) },
                singleLine = true,
                trailingIcon = {
                    IconButton({
                        browser.filter = ""
                        filtering = false
                    }) { Icon(Icons.Default.Close, stringResource(R.string.close_filter)) }
                },
            )
        }
        when {
            detail != null ->
                Tracks(app, detail.listing, stringResource(R.string.no_song_here)) { browser.refresh(detail) }
            browser.searching ->
                Pages(listOf(stringResource(R.string.songs), stringResource(R.string.playlists))) { page ->
                    if (page == 0) {
                        if (browser.songs.items == null && !browser.songs.loading && browser.songs.error.isEmpty()) {
                            Hint(stringResource(R.string.type_a_title_or_an_artist_then))
                        } else {
                            Tracks(app, browser.songs, stringResource(R.string.no_results_found_try_a_different_song), browser::search)
                        }
                    } else {
                        Playlists(app, browser.found, stringResource(R.string.no_playlist_found), browser::search)
                    }
                }
            else -> {
                val country = when (val region = browser.region) {
                    "" -> ""
                    Regions.GLOBAL -> stringResource(R.string.global)
                    else -> Regions.name(region, locale)
                }
                Pages(
                    listOf(if (country.isEmpty()) stringResource(R.string.top_100) else stringResource(R.string.top_100_2, country), stringResource(R.string.top_100_world), stringResource(R.string.my_playlists)),
                    reselected = {
                        if (it < 2) browser.loadTop(world = it == 1, force = true) else browser.loadLibrary()
                    },
                    modifier = Modifier.tourTarget("tabs"),
                ) { page ->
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
                                Hint(stringResource(R.string.connect_youtube_music_to_see_your_playlists), stringResource(R.string.connect_youtube_music)) {
                                    actions.signIn()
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

/** Swipeable tabs; tapping the current one again refreshes it. */
@Composable
fun Pages(
    titles: List<String>,
    modifier: Modifier = Modifier,
    reselected: (Int) -> Unit = {},
    content: @Composable (Int) -> Unit,
) {
    val pager = rememberPagerState { titles.size }
    val scope = rememberCoroutineScope()
    PrimaryScrollableTabRow(
        pager.currentPage.coerceAtMost(titles.lastIndex), modifier.fillMaxWidth(), edgePadding = 8.dp) {
        titles.forEachIndexed { i, title ->
            Tab(
                selected = pager.currentPage == i,
                onClick = {
                    if (pager.currentPage == i) reselected(i) else scope.launch { pager.animateScrollToPage(i) }
                },
                text = { Text(title, maxLines = 1) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalPager(pager, Modifier.fillMaxSize()) { content(it) }
}

@Composable
private fun Tracks(app: ShokzApp, listing: Listing<Track>, empty: String, retry: () -> Unit) {
    val browser = app.browser
    val sort = browser.sort
    val filter = browser.filter
    val tracks = remember(listing.items, sort, filter) { listing.items.orEmpty().sortedFor(sort, filter) }
    Column(Modifier.fillMaxSize()) {
        ListStatus(listing, empty, retry)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 8.dp)) {
            items(tracks, key = { it.videoId }) { track -> TrackLine(app, track) }
        }
    }
}

@Composable
private fun TrackLine(app: ShokzApp, track: Track) {
    val browser = app.browser
    val selected = browser.selected(track)
    Line(
        track.title,
        listOf(track.artist, track.duration).filter { it.isNotEmpty() }.joinToString(" · "),
        Modifier.background(
            if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
        leading = { PlayButton(app, browser.playable(track)) },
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
    Column(Modifier.fillMaxSize()) {
        ListStatus(listing, empty, retry)
        LazyColumn(Modifier.fillMaxSize()) {
            items(listing.items.orEmpty(), key = { it.id }) { playlist ->
                Line(
                    playlist.title,
                    playlist.count,
                    onClick = { browser.open(playlist) },
                    leading = {
                        IconButton({ browser.open(playlist) }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.open))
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
}
