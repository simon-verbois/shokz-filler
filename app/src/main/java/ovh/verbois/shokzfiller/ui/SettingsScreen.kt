package ovh.verbois.shokzfiller.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.BuildConfig
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.books.Audiobookshelf
import ovh.verbois.shokzfiller.core.BookOptions
import ovh.verbois.shokzfiller.core.Voice
import ovh.verbois.shokzfiller.core.Voices
import ovh.verbois.shokzfiller.data.Config
import ovh.verbois.shokzfiller.data.displayMessage
import ovh.verbois.shokzfiller.player.Playable
import ovh.verbois.shokzfiller.player.Source
import ovh.verbois.shokzfiller.search.Regions
import ovh.verbois.shokzfiller.update.UpdateStage

const val SUPPORT_URL = "https://buymeacoffee.com/simonverbois"

/** One sub-page of the settings each. */
private enum class Part(val title: Int, val description: Int) {
    YouTube(R.string.youtube_music, R.string.settings_music_description),
    Books(R.string.audiobookshelf, R.string.settings_books_description),
    LocalFiles(R.string.local_mp3_files, R.string.settings_local_description),
    Updates(R.string.updates, R.string.settings_updates_description),
    Help(R.string.help, R.string.guided_tour_youtube_engine),
    About(R.string.about, R.string.what_new_support),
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
    val content: @Composable () -> Unit = {
        val sub: @Composable (Part) -> Unit = { open ->
            // A scroll position of its own for each sub-page.
            val scroll = key(open) { rememberScrollState() }
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(LocalListPadding.current)) {
                Column(Modifier.readable(FORM_WIDTH).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (open) {
                        Part.YouTube -> YouTubeSection(app, actions, draft) { draft = it }
                        Part.Books -> {
                            SettingsCard(stringResource(R.string.server)) { CardBody { AccountSection(app) } }
                            SettingsCard(stringResource(R.string.audio)) {
                                SwitchRow(stringResource(R.string.same_sound_on_both_sides),
                                    stringResource(R.string.mix_the_left_and_right_channels_so), draft.sameAudioBooks) {
                                    draft = draft.copy(sameAudioBooks = it)
                                }
                            }
                            Announcements(app, draft) { draft = it }
                        }
                        Part.LocalFiles ->
                            SettingsCard(stringResource(R.string.audio)) {
                                SwitchRow(stringResource(R.string.same_sound_on_both_sides),
                                    stringResource(R.string.mix_the_left_and_right_channels_of), draft.sameAudioLocal) {
                                    draft = draft.copy(sameAudioLocal = it)
                                }
                            }
                        Part.Updates -> Updates(app, actions, draft) { draft = it }
                        Part.Help -> {
                            SettingsCard(stringResource(R.string.guided_tour)) {
                                CardBody {
                                    Caption(stringResource(R.string.review_how_to_connect_your_headset_find))
                                    FilledTonalButton(actions.tour, Modifier.fillMaxWidth()) { Text(stringResource(R.string.guided_tour)) }
                                }
                            }
                            SettingsCard(stringResource(R.string.youtube_engine)) { CardBody { Engine(app) } }
                        }
                        Part.About -> About()
                    }
                }
            }
        }
        val listScroll = rememberScrollState()
        Column(Modifier.fillMaxSize()) {
            if (error.isNotEmpty()) {
                Text(error, Modifier.padding(LocalListPadding.current).padding(16.dp), color = MaterialTheme.colorScheme.error)
            }
            val open = part
            when {
                twoPane -> {
                    val shown = open ?: Part.YouTube
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(listScroll).padding(LocalListPadding.current)) {
                            Index(app, draft, shown) { part = it }
                        }
                        VerticalDivider()
                        Box(Modifier.weight(1f)) { sub(shown) }
                    }
                }
                open == null ->
                    Column(Modifier.fillMaxSize().verticalScroll(listScroll).padding(LocalListPadding.current)) {
                        Column(Modifier.readable(FORM_WIDTH)) { Index(app, draft, null) { part = it } }
                    }
                else -> sub(open)
            }
        }
    }
    var bars by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBottomBars provides with(density) { bars.toDp() }) {
            GlassPage({
                GlassTopBar(
                    title = {
                        BarTitle(stringResource(if (twoPane) R.string.settings else part?.title ?: R.string.settings))
                    },
                    navigation = {
                        IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                    },
                    actions =
                        if (changed) {
                            {
                                TextButton({ draft = saved }) { Text(stringResource(R.string.discard)) }
                                TextButton({ save() }) { Text(stringResource(R.string.save)) }
                            }
                        } else {
                            null
                        },
                )
            }, content = content)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).onSizeChanged { bars = it.height }
                .navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
            PlayerBar(app)
        }
    }
    if (leaving) {
        GlassAlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.save_your_changes)) },
            confirmButton = {
                TextButton({
                    leaving = false
                    if (save()) onClose()
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton({
                    leaving = false
                    draft = saved
                    onClose()
                }) { Text(stringResource(R.string.discard)) }
            },
        )
    }
}

/** The list of sub-pages, each with what it is currently set to. */
@Composable
private fun Index(app: ShokzApp, draft: Config, shown: Part?, open: (Part) -> Unit) {
    val cookies by app.youtubeCookies.collectAsState()
    val connection by app.connection.collectAsState()

    @Composable
    fun row(part: Part, icon: Int, summary: String? = null) =
        LinkRow(stringResource(part.title), summary ?: stringResource(part.description), painterResource(icon), part == shown) {
            open(part)
        }

    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        SettingsCard(stringResource(R.string.settings_sources)) {
            Column(Modifier.tourTarget("accounts")) {
                row(Part.YouTube, R.drawable.ic_music,
                    if (cookies == null) stringResource(R.string.not_connected) else stringResource(R.string.connected))
                Hairline(64)
                row(Part.Books, R.drawable.ic_book,
                    connection?.let { stringResource(R.string.connected_as, it.username) } ?: stringResource(R.string.not_connected))
            }
            Hairline(64)
            row(Part.LocalFiles, R.drawable.ic_folder,
                if (draft.sameAudioLocal) stringResource(R.string.same_sound_on_both_sides) else stringResource(R.string.stereo))
        }
        SettingsCard(stringResource(R.string.settings_app)) {
            row(Part.Updates, R.drawable.ic_download, stringResource(R.string.version_number, BuildConfig.VERSION_NAME))
            Hairline(64)
            row(Part.Help, R.drawable.ic_help)
            Hairline(64)
            row(Part.About, R.drawable.ic_info)
        }
    }
}

@Composable
private fun Caption(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun <T> Choice(label: String, current: T, options: List<T>, name: (T) -> String, onChange: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        LinkRow(label, name(current)) { open = true }
        DropdownMenu(
            open,
            { open = false },
            Modifier.glass(RoundedCornerShape(22.dp), DENSE_GLASS),
            shape = RoundedCornerShape(22.dp),
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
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
    val resources = LocalResources.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val cookies by app.youtubeCookies.collectAsState()
    SettingsCard(resources.getString(R.string.settings_account)) {
        CardBody {
            if (cookies == null) {
                Caption(resources.getString(R.string.connect_to_see_my_playlists_google_own))
                Button(actions.signIn, Modifier.fillMaxWidth()) { Text(resources.getString(R.string.connect_youtube_music)) }
            } else {
                Text(resources.getString(R.string.connected))
                FilledTonalButton(app::signOut, Modifier.fillMaxWidth()) { Text(resources.getString(R.string.disconnect)) }
            }
        }
    }
    SettingsCard {
        Choice(
            resources.getString(R.string.chart_region),
            draft.region,
            listOf("") + Regions.all,
            {
                when (it) {
                    "" -> resources.getString(R.string.automatic_detected_from_your_connection)
                    Regions.GLOBAL -> resources.getString(R.string.global)
                    else -> Regions.name(it, locale)
                }
            },
        ) { onChange(draft.copy(region = it)) }
        CardBody { Caption(resources.getString(R.string.choose_the_country_used_for_the_local)) }
    }
    SettingsCard(resources.getString(R.string.audio)) {
        SwitchRow(resources.getString(R.string.same_sound_on_both_sides),
            resources.getString(R.string.mix_the_left_and_right_channels_so), draft.sameAudioYoutube) {
            onChange(draft.copy(sameAudioYoutube = it))
        }
    }
}

@Composable
private fun AccountSection(app: ShokzApp) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val connection by app.connection.collectAsState()
    val scope = rememberCoroutineScope()
    connection?.let {
        Text(resources.getString(R.string.signed_in_as, it.username))
        Caption(it.server)
        TestBookConnection(it)
        FilledTonalButton({ app.connect(null) }, Modifier.fillMaxWidth()) { Text(resources.getString(R.string.forget_this_server)) }
        return
    }
    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), label = { Text(resources.getString(R.string.server_address)) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), label = { Text(resources.getString(R.string.username)) }, singleLine = true)
    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text(resources.getString(R.string.password)) },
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
                    message = e.displayMessage(context) ?: resources.getString(R.string.could_not_connect)
                } finally {
                    busy = false
                }
            }
        },
        Modifier.fillMaxWidth(),
        enabled = !busy,
    ) { Text(if (busy) resources.getString(R.string.connecting) else resources.getString(R.string.connect)) }
}

@Composable
private fun TestBookConnection(connection: Audiobookshelf) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var testing by remember(connection) { mutableStateOf(false) }
    var result by remember(connection) { mutableStateOf<String?>(null) }
    var error by remember(connection) { mutableStateOf<String?>(null) }
    FilledTonalButton(
        {
            testing = true
            result = null
            error = null
            scope.launch {
                try {
                    result = if (connection.libraries().isEmpty()) {
                        resources.getString(R.string.connection_works_but_this_account_has_no)
                    } else {
                        resources.getString(R.string.connection_works_audiobook_libraries_are_accessible)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.displayMessage(context) ?: resources.getString(R.string.could_not_reach_audiobookshelf)
                } finally {
                    testing = false
                }
            }
        },
        Modifier.fillMaxWidth(),
        enabled = !testing,
    ) { Text(if (testing) resources.getString(R.string.testing) else resources.getString(R.string.test_connection)) }
    result?.let { Caption(it) }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Announcements(app: ShokzApp, draft: Config, onChange: (Config) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val books = draft.books
    fun set(value: BookOptions) = onChange(draft.copy(books = value))
    val voice = Voices.of(books.voice)
    val progress by app.voices.progress.collectAsState()
    val player by app.player.state.collectAsState()
    val id = "voice:${voice.code}:${books.rate}"
    SettingsCard(resources.getString(R.string.chapter_announcements)) {
        SwitchRow(resources.getString(R.string.announce_the_book_before_chapter_1), null, books.announce) {
            set(books.copy(announce = it))
        }
        Hairline()
        SwitchRow(resources.getString(R.string.announce_the_following_chapters), null, books.announceChapters) {
            set(books.copy(announceChapters = it))
        }
        CardBody {
            Caption(resources.getString(R.string.add_a_spoken_introduction_before_each_exported))
            if (books.announce) {
                OutlinedTextField(books.template, { set(books.copy(template = it)) }, Modifier.fillMaxWidth(),
                    label = { Text(resources.getString(R.string.first_chapter)) })
            }
            if (books.announceChapters) {
                OutlinedTextField(books.chapterTemplate, { set(books.copy(chapterTemplate = it)) }, Modifier.fillMaxWidth(),
                    label = { Text(resources.getString(R.string.other_chapters)) })
            }
            val variables = BookOptions.variables.joinToString(" ") { "$$it" }
            Caption(resources.getString(R.string.variables, variables))
        }
    }
    SettingsCard {
        Choice(resources.getString(R.string.piper_voice), Voices.of(books.voice), Voices.all, Voice::label) {
            set(books.copy(voice = it.code))
        }
        Hairline()
        CardBody {
            Caption(resources.getString(R.string.speed_percent, books.rate))
            Caption(resources.getString(R.string.change_how_quickly_the_chapter_announcements_are))
            Slider(books.rate.toFloat(), { set(books.copy(rate = it.roundToInt())) }, valueRange = 60f..120f)
                FilledTonalButton(
                    {
                        app.player.toggle(
                            Playable(id, resources.getString(R.string.voice_preview, voice.label), inSystem = false) { _ ->
                                val output = File(context.cacheDir, "listen/preview.wav").apply { parentFile?.mkdirs() }
                                app.speech.synthesize(voice.sample, voice, books.rate, output)
                                Source.Local(output)
                            })
                    },
                    Modifier.fillMaxWidth(),
                ) { Text(if (player.id == id && player.playing) resources.getString(R.string.pause_preview) else resources.getString(R.string.preview_the_voice)) }
                progress?.let { (code, fraction) ->
                    Caption(resources.getString(R.string.downloading_item, Voices.of(code).label))
                    LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth())
                }
                if (player.id == id && player.error.isNotEmpty()) Text(player.error, color = MaterialTheme.colorScheme.error)
                if (!app.voices.installed(voice) && progress == null) {
                    Caption(resources.getString(R.string.the_voice_about_65_mb_is_downloaded))
                }
        }
    }
}

@Composable
private fun Updates(app: ShokzApp, actions: Actions, draft: Config, onChange: (Config) -> Unit) {
    val state by app.updates.state.collectAsState()
    SettingsCard(stringResource(R.string.version_number, BuildConfig.VERSION_NAME)) {
        SwitchRow(stringResource(R.string.check_for_updates_at_startup),
            stringResource(R.string.check_for_a_new_app_version_when), draft.checkUpdates) {
            onChange(draft.copy(checkUpdates = it))
        }
        Hairline()
        CardBody {
            UpdateStatus(app, actions)
            FilledTonalButton(
                { app.updates.check() },
                Modifier.fillMaxWidth(),
                enabled = state.stage != UpdateStage.Checking && state.stage != UpdateStage.Downloading,
            ) { Text(stringResource(R.string.check_now)) }
        }
    }
}

/** Where the update stands. A dialog has its own row for the [buttons]. */
@Composable
fun UpdateStatus(app: ShokzApp, actions: Actions, buttons: Boolean = true) {
    val state by app.updates.state.collectAsState()
    val version = state.release?.version.orEmpty()
    when (state.stage) {
        UpdateStage.Idle -> Unit
        UpdateStage.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
        UpdateStage.UpToDate -> Text(stringResource(R.string.you_have_the_latest_version))
        UpdateStage.Downloading -> {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.downloading_item, version), Modifier.weight(1f))
                Text("${(state.progress * 100).toInt()} %")
            }
            LinearProgressIndicator({ state.progress }, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), drawStopIndicator = {})
            if (buttons) UpdateButton(app, actions, Modifier.fillMaxWidth())
        }
        UpdateStage.Installing -> {
            Text(stringResource(R.string.installing, version))
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp))
        }
        UpdateStage.Available, UpdateStage.Failed -> {
            if (state.message.isNotEmpty()) Text(state.message, color = MaterialTheme.colorScheme.error)
            state.release?.let { release ->
                Text(stringResource(R.string.version_is_available, version))
                if (release.notes.isNotBlank()) {
                    Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
                        release.notes.lines().filter { it.isNotBlank() }.forEach { line ->
                            val text = line.trim().replace("**", "")
                            if (text.startsWith("- ")) {
                                Row {
                                    Caption("•  ")
                                    Caption(text.drop(2))
                                }
                            } else {
                                Caption(text.trimStart('#', ' '))
                            }
                        }
                    }
                }
                if (!release.installable) Caption(stringResource(R.string.this_release_has_no_build_for_this))
                if (buttons) UpdateButton(app, actions, Modifier.fillMaxWidth())
            }
        }
    }
}

/** What can be done about the update now: get it, or give up on the download. */
@Composable
fun UpdateButton(app: ShokzApp, actions: Actions, modifier: Modifier = Modifier) {
    val state by app.updates.state.collectAsState()
    when (state.stage) {
        UpdateStage.Downloading -> TextButton({ app.updates.cancel() }, modifier) { Text(stringResource(R.string.cancel)) }
        UpdateStage.Available, UpdateStage.Failed ->
            if (state.release?.installable == true) {
                Button(actions.install, modifier) {
                    Text(stringResource(if (state.stage == UpdateStage.Failed) R.string.retry else R.string.install))
                }
            }
        else -> Unit
    }
}

@Composable
private fun Engine(app: ShokzApp) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Caption(resources.getString(R.string.if_downloads_start_failing_update_the_youtube, BuildConfig.YTDLP_VERSION))
    FilledTonalButton(
        {
            busy = true
            scope.launch {
                message =
                    try {
                        resources.getString(R.string.yt_dlp_is_ready, app.engine.update())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        resources.getString(R.string.update_failed_check_your_connection)
                    }
                busy = false
            }
        },
        Modifier.fillMaxWidth(),
        enabled = !busy,
    ) { Text(if (busy) resources.getString(R.string.updating) else resources.getString(R.string.update_engine)) }
    if (message.isNotEmpty()) Caption(message)
}

@Composable
private fun About() {
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    var changelog by remember { mutableStateOf<String?>(null) }
    SettingsCard {
        CardBody {
            FilledTonalButton(
                { changelog = context.assets.open("CHANGELOG.md").bufferedReader().readText() },
                Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.what_new)) }
            Button({ browser.openUri(SUPPORT_URL) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.buy_me_a_coffee)) }
            Caption(stringResource(R.string.licensing_summary))
        }
    }
    changelog?.let { text ->
        GlassAlertDialog(
            onDismissRequest = { changelog = null },
            title = { Text(stringResource(R.string.what_new)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(text.lineSequence().filterNot { it.startsWith("# ") }.joinToString("\n") { line ->
                        line.removePrefix("## ").replace("**", "").replaceFirst(Regex("^- "), "• ")
                    }.trim())
                }
            },
            confirmButton = { TextButton({ changelog = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}
