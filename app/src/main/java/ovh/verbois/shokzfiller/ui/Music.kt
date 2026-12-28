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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.core.Track
import ovh.verbois.shokzfiller.search.Regions

@Composable
fun MusicScreen(app: ShokzApp, actions: Actions) {
    val browser = app.browser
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
        Sort.entries.map { sort -> MenuItem(sort.label, checked = browser.sort == sort) { browser.sort = sort } } +
            MenuItem("Filter this list", checked = filtering) {
                filtering = !filtering
                if (!filtering) browser.filter = ""
            }

    Column(Modifier.fillMaxSize()) {
        when {
            detail != null ->
                TopAppBar(
                    navigationIcon = { IconButton({ browser.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                    title = { Title(detail.title, if (detail.playlist != null) "Playlist" else "Artist") },
                    actions = {
                        IconButton({
                            detail.listing.items?.let {
                                browser.add(it)
                                if (detail.playlist != null) browser.suggested = detail.title
                            }
                        }) { Icon(Icons.Default.Add, "Add all to the send list") }
                        OverflowMenu(menu + MenuItem("Refresh") { browser.refresh(detail) })
                    },
                )
            browser.searching ->
                SearchBar(browser.query, "Songs, artists or playlists", { browser.query = it }, browser::search) {
                    browser.closeSearch()
                }
            else ->
                TopAppBar(
                    navigationIcon = { Logo() },
                    title = { Text("YT Music") },
                    actions = {
                        IconButton({ browser.searching = true }, Modifier.tourTarget("search")) {
                            Icon(Icons.Default.Search, "Search")
                        }
                        OverflowMenu(menu)
                        IconButton(actions.settings, Modifier.tourTarget("settings")) {
                            Icon(Icons.Default.Settings, "Settings")
                        }
                    },
                )
        }
        if (filtering) {
            OutlinedTextField(
                browser.filter,
                { browser.filter = it },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                label = { Text("Filter by title, artist or album") },
                singleLine = true,
                trailingIcon = {
                    IconButton({
                        browser.filter = ""
                        filtering = false
                    }) { Icon(Icons.Default.Close, "Close filter") }
                },
            )
        }
        when {
            detail != null ->
                Tracks(app, detail.listing, "No song here") { browser.refresh(detail) }
            browser.searching ->
                Pages(listOf("Songs", "Playlists")) { page ->
                    if (page == 0) {
                        if (browser.songs.items == null && !browser.songs.loading && browser.songs.error.isEmpty()) {
                            Hint("Type a title or an artist, then press Search.")
                        } else {
                            Tracks(app, browser.songs, "No results found\nTry a different song or artist.", browser::search)
                        }
                    } else {
                        Playlists(app, browser.found, "No playlist found", browser::search)
                    }
                }
            else -> {
                val country = browser.region.let { if (it.isEmpty()) "" else Regions.name(it) }
                Pages(
                    listOf(if (country.isEmpty()) "Top 100" else "Top 100 $country", "Top 100 World", "My playlists"),
                    reselected = {
                        if (it < 2) browser.loadTop(world = it == 1, force = true) else browser.loadLibrary()
                    },
                    modifier = Modifier.tourTarget("tabs"),
                ) { page ->
                    when (page) {
                        0 -> Tracks(app, browser.local, "The chart is empty") { browser.loadTop(world = false, force = true) }
                        1 -> {
                            LaunchedEffect(Unit) {
                                if (browser.world.items == null && !browser.world.loading && browser.world.error.isEmpty()) {
                                    browser.loadTop(world = true)
                                }
                            }
                            Tracks(app, browser.world, "The chart is empty") { browser.loadTop(world = true, force = true) }
                        }
                        else ->
                            if (cookies == null) {
                                Hint("Connect YouTube Music to see your playlists and liked songs.", "Connect YouTube Music") {
                                    actions.signIn()
                                }
                            } else {
                                Playlists(app, browser.library, "No playlist in this account", browser::loadLibrary)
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
                if (selected) "Remove from the send list" else "Add to the send list",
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
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open")
                        }
                    },
                ) {
                    if (browser.expanding(playlist.id)) {
                        CircularProgressIndicator(Modifier.padding(12.dp))
                    } else {
                        IconButton({ browser.add(playlist) }) {
                            Icon(Icons.Default.Add, "Add the whole playlist", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
