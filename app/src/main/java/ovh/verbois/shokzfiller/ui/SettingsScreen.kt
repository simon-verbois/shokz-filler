package ovh.verbois.shokzfiller.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.BuildConfig
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.books.Audiobookshelf
import ovh.verbois.shokzfiller.core.BookOptions
import ovh.verbois.shokzfiller.core.Voice
import ovh.verbois.shokzfiller.core.Voices
import ovh.verbois.shokzfiller.data.Config
import ovh.verbois.shokzfiller.player.Playable
import ovh.verbois.shokzfiller.player.Source
import ovh.verbois.shokzfiller.search.Regions
import ovh.verbois.shokzfiller.update.UpdateStage

const val SUPPORT_URL = "https://buymeacoffee.com/simonverbois"

/** One sub-page of the settings each. */
private enum class Part(val title: String) {
    YouTube("YouTube Music"),
    Books("Audiobookshelf"),
    LocalFiles("Local MP3 files"),
    Updates("Updates"),
    Help("Help"),
    About("About"),
}

@Composable
fun SettingsScreen(app: ShokzApp, actions: Actions, onClose: () -> Unit) {
    val saved by app.settings.config.collectAsState()
    var draft by remember(saved) { mutableStateOf(saved) }
    var leaving by remember { mutableStateOf(false) }
    var part by rememberSaveable { mutableStateOf<Part?>(null) }
    var error by remember { mutableStateOf("") }
    val changed = draft != saved
    fun save(): Boolean =
        try {
            app.settings.save(draft)
            error = ""
            true
        } catch (e: IllegalArgumentException) {
            error = e.message.orEmpty()
            false
        }
    val twoPane = windowWidth() >= TWO_PANE_WIDTH
    val back = {
        when {
            part != null && !twoPane -> part = null
            changed -> leaving = true
            else -> onClose()
        }
    }
    androidx.activity.compose.BackHandler { back() }
    Scaffold(
        bottomBar = { PlayerBar(app) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                title = {
                    Text(part?.title?.takeUnless { twoPane } ?: "Settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    if (changed) {
                        TextButton({ draft = saved }) { Text("Discard") }
                        TextButton({ save() }) { Text("Save") }
                    }
                },
            )
        },
    ) { padding ->
        val sub: @Composable (Part) -> Unit = { open ->
            // A scroll position of its own for each sub-page.
            val scroll = key(open) { rememberScrollState() }
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Column(Modifier.readable(FORM_WIDTH).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (open) {
                        Part.YouTube -> YouTubeSection(app, actions, draft) { draft = it }
                        Part.Books -> {
                            Heading("Server")
                            AccountSection(app)
                            HorizontalDivider()
                            Heading("Audio")
                            Toggle("Convert to mono", draft.monoBooks) { draft = draft.copy(monoBooks = it) }
                            HorizontalDivider()
                            Heading("Chapter announcements")
                            Announcements(app, draft) { draft = it }
                        }
                        Part.LocalFiles -> {
                            Toggle("Convert to mono", draft.monoLocal) { draft = draft.copy(monoLocal = it) }
                            Caption("Applies to new conversions once saved; off keeps stereo.")
                        }
                        Part.Updates -> Updates(app, actions, draft) { draft = it }
                        Part.Help -> {
                            OutlinedButton(actions.tour, Modifier.fillMaxWidth()) { Text("Guided tour") }
                            Engine(app)
                        }
                        Part.About -> About()
                    }
                }
            }
        }
        val listScroll = rememberScrollState()
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (error.isNotEmpty()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            val open = part
            when {
                twoPane -> {
                    val shown = open ?: Part.YouTube
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(listScroll)) {
                            Index(app, draft, shown) { part = it }
                        }
                        VerticalDivider()
                        Box(Modifier.weight(1f)) { sub(shown) }
                    }
                }
                open == null ->
                    Column(Modifier.fillMaxSize().verticalScroll(listScroll)) {
                        Column(Modifier.readable(FORM_WIDTH)) { Index(app, draft, null) { part = it } }
                    }
                else -> sub(open)
            }
        }
    }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Save your changes?") },
            confirmButton = {
                TextButton({
                    leaving = false
                    if (save()) onClose()
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton({
                    leaving = false
                    draft = saved
                    onClose()
                }) { Text("Discard") }
            },
        )
    }
}

/** The list of sub-pages, each with what it is currently set to. */
@Composable
private fun Index(app: ShokzApp, draft: Config, shown: Part?, open: (Part) -> Unit) {
    val cookies by app.youtubeCookies.collectAsState()
    val connection by app.connection.collectAsState()
    fun mono(value: Boolean) = if (value) "Mono" else "Stereo"

    @Composable
    fun row(part: Part, summary: String) =
        ListItem(
            headlineContent = { Text(part.title) },
            supportingContent = { Text(summary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
            modifier = Modifier.clickable { open(part) },
            colors =
                ListItemDefaults.colors(
                    containerColor =
                        if (part == shown) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surface),
        )

    Column(Modifier.tourTarget("accounts")) {
        row(Part.YouTube, if (cookies == null) "Not connected" else "Connected")
        row(Part.Books, connection?.let { "Connected as ${it.username}" } ?: "Not connected")
    }
    row(Part.LocalFiles, mono(draft.monoLocal))
    HorizontalDivider()
    row(Part.Updates, "Version ${BuildConfig.VERSION_NAME}")
    row(Part.Help, "Guided tour, YouTube engine")
    row(Part.About, "What's new, support")
}

@Composable
private fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
private fun Caption(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }

@Composable
private fun <T> Choice(label: String, current: T, options: List<T>, name: (T) -> String, onChange: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Caption(label)
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text(name(current)) }
        DropdownMenu(open, { open = false }) {
            options.forEach { option ->
                DropdownMenuItem({ Text(name(option)) }, {
                    open = false
                    onChange(option)
                })
            }
        }
    }
}

@Composable
private fun YouTubeSection(app: ShokzApp, actions: Actions, draft: Config, onChange: (Config) -> Unit) {
    val cookies by app.youtubeCookies.collectAsState()
    if (cookies == null) {
        Caption("Connect to see My playlists. Google's own sign-in page opens; only the YouTube session is kept.")
        Button(actions.signIn, Modifier.fillMaxWidth()) { Text("Connect YouTube Music") }
    } else {
        Text("Connected")
        OutlinedButton(app::signOut, Modifier.fillMaxWidth()) { Text("Disconnect") }
    }
    Choice(
        "Chart region",
        draft.region,
        listOf("") + Regions.all,
        { if (it.isEmpty()) "Automatic (detected from your connection)" else Regions.name(it) },
    ) { onChange(draft.copy(region = it)) }
    Toggle("Convert to mono", draft.monoYoutube) { onChange(draft.copy(monoYoutube = it)) }
}

@Composable
private fun AccountSection(app: ShokzApp) {
    val connection by app.connection.collectAsState()
    val scope = rememberCoroutineScope()
    connection?.let {
        Text("Connected as ${it.username}")
        Caption(it.server)
        OutlinedButton({ app.connect(null) }, Modifier.fillMaxWidth()) { Text("Forget this server") }
        return
    }
    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), label = { Text("Server address") },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), label = { Text("Username") }, singleLine = true)
    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
    Button(
        {
            busy = true
            message = ""
            scope.launch {
                try {
                    app.connect(Audiobookshelf.login(server, user, password))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message = e.message ?: "Could not connect"
                } finally {
                    busy = false
                }
            }
        },
        Modifier.fillMaxWidth(),
        enabled = !busy,
    ) { Text(if (busy) "Connecting…" else "Connect") }
}

@Composable
private fun Announcements(app: ShokzApp, draft: Config, onChange: (Config) -> Unit) {
    val books = draft.books
    fun set(value: BookOptions) = onChange(draft.copy(books = value))
    Toggle("Announce the book before chapter 1", books.announce) { set(books.copy(announce = it)) }
    if (books.announce) {
        OutlinedTextField(books.template, { set(books.copy(template = it)) }, Modifier.fillMaxWidth(),
            label = { Text("First chapter") })
    }
    Toggle("Announce the following chapters", books.announceChapters) { set(books.copy(announceChapters = it)) }
    if (books.announceChapters) {
        OutlinedTextField(books.chapterTemplate, { set(books.copy(chapterTemplate = it)) }, Modifier.fillMaxWidth(),
            label = { Text("Other chapters") })
    }
    Caption("Variables: " + BookOptions.variables.joinToString(" ") { "$$it" })
    Choice("Piper voice", Voices.of(books.voice), Voices.all, Voice::label) { set(books.copy(voice = it.code)) }
    Caption("Speed ${books.rate}%")
    Slider(books.rate.toFloat(), { set(books.copy(rate = it.roundToInt())) }, valueRange = 60f..120f)
    val voice = Voices.of(books.voice)
    val progress by app.voices.progress.collectAsState()
    val player by app.player.state.collectAsState()
    val context = LocalContext.current
    val id = "voice:${voice.code}:${books.rate}"
    OutlinedButton(
        {
            app.player.toggle(
                Playable(id, "Voice preview — ${voice.label}") { _ ->
                    val output = File(context.cacheDir, "listen/preview.wav").apply { parentFile?.mkdirs() }
                    app.speech.synthesize(voice.sample, voice, books.rate, output)
                    Source.Local(output)
                })
        },
        Modifier.fillMaxWidth(),
    ) { Text(if (player.id == id && player.playing) "Pause preview" else "Preview the voice") }
    progress?.let { (code, fraction) ->
        Caption("Downloading ${Voices.of(code).label}…")
        LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth())
    }
    if (player.id == id && player.error.isNotEmpty()) Text(player.error, color = MaterialTheme.colorScheme.error)
    if (!app.voices.installed(voice) && progress == null) {
        Caption("The voice (about 65 MB) is downloaded the first time you use it, then works offline.")
    }
}

@Composable
private fun Updates(app: ShokzApp, actions: Actions, draft: Config, onChange: (Config) -> Unit) {
    val state by app.updates.state.collectAsState()
    Text("Version ${BuildConfig.VERSION_NAME}")
    Toggle("Check for updates at startup", draft.checkUpdates) { onChange(draft.copy(checkUpdates = it)) }
    UpdateStatus(app, actions)
    OutlinedButton(
        { app.updates.check() },
        Modifier.fillMaxWidth(),
        enabled = state.stage != UpdateStage.Checking && state.stage != UpdateStage.Downloading,
    ) { Text("Check now") }
}

@Composable
fun UpdateStatus(app: ShokzApp, actions: Actions) {
    val state by app.updates.state.collectAsState()
    when (state.stage) {
        UpdateStage.Idle -> Unit
        UpdateStage.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
        UpdateStage.UpToDate -> Text("You have the latest version.")
        UpdateStage.Downloading -> {
            Text("Downloading ${state.release?.version}…")
            LinearProgressIndicator({ state.progress }, Modifier.fillMaxWidth())
            TextButton({ app.updates.cancel() }) { Text("Cancel") }
        }
        UpdateStage.Installing -> Text("Installing ${state.release?.version}…")
        UpdateStage.Available, UpdateStage.Failed -> {
            if (state.message.isNotEmpty()) Text(state.message, color = MaterialTheme.colorScheme.error)
            state.release?.let { release ->
                Text("Version ${release.version} is available.")
                if (release.notes.isNotBlank()) Caption(release.notes.take(1500))
                if (release.installable) {
                    Button(actions.install, Modifier.fillMaxWidth()) { Text("Install") }
                } else {
                    Caption("This release has no build for this phone.")
                }
            }
        }
    }
}

@Composable
private fun Engine(app: ShokzApp) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Caption("If downloads start failing, update the YouTube engine (yt-dlp ${BuildConfig.YTDLP_VERSION} is built in).")
    OutlinedButton(
        {
            busy = true
            scope.launch {
                message =
                    try {
                        "yt-dlp ${app.engine.update()} is ready"
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "Update failed: check your connection"
                    }
                busy = false
            }
        },
        Modifier.fillMaxWidth(),
        enabled = !busy,
    ) { Text(if (busy) "Updating…" else "Update engine") }
    if (message.isNotEmpty()) Caption(message)
}

@Composable
private fun About() {
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    var changelog by remember { mutableStateOf<String?>(null) }
    OutlinedButton(
        { changelog = context.assets.open("CHANGELOG.md").bufferedReader().readText() },
        Modifier.fillMaxWidth(),
    ) { Text("What's new") }
    Button({ browser.openUri(SUPPORT_URL) }, Modifier.fillMaxWidth()) { Text("☕ Buy Me a Coffee") }
    Caption("Shokz Filler is free software (GPL-3.0). It includes yt-dlp, ffmpeg, QuickJS, Python and sherpa-onnx.")
    changelog?.let { text ->
        AlertDialog(
            onDismissRequest = { changelog = null },
            title = { Text("What's new") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(text.lineSequence().filterNot { it.startsWith("# ") }.joinToString("\n") { line ->
                        line.removePrefix("## ").replace("**", "").replaceFirst(Regex("^- "), "• ")
                    }.trim())
                }
            },
            confirmButton = { TextButton({ changelog = null }) { Text("Close") } },
        )
    }
}
