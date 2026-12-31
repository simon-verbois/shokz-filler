package ovh.verbois.shokzfiller

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.net.toUri
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ovh.verbois.shokzfiller.books.Audiobookshelf
import ovh.verbois.shokzfiller.books.BookExport
import ovh.verbois.shokzfiller.books.BookFolders
import ovh.verbois.shokzfiller.books.Connection
import ovh.verbois.shokzfiller.core.Audiobook
import ovh.verbois.shokzfiller.core.Naming
import ovh.verbois.shokzfiller.core.Order
import ovh.verbois.shokzfiller.core.Track
import ovh.verbois.shokzfiller.data.ChartCache
import ovh.verbois.shokzfiller.data.CoverStore
import ovh.verbois.shokzfiller.data.PlaylistCache
import ovh.verbois.shokzfiller.data.Settings
import ovh.verbois.shokzfiller.data.SongCache
import ovh.verbois.shokzfiller.data.displayMessage
import ovh.verbois.shokzfiller.device.DeviceCopier
import ovh.verbois.shokzfiller.device.Journal
import ovh.verbois.shokzfiller.device.SafFolder
import ovh.verbois.shokzfiller.device.SystemEntries
import ovh.verbois.shokzfiller.device.path
import ovh.verbois.shokzfiller.media.LocalImport
import ovh.verbois.shokzfiller.media.PiperSpeech
import ovh.verbois.shokzfiller.media.VoiceStore
import ovh.verbois.shokzfiller.media.YtDlpEngine
import ovh.verbois.shokzfiller.player.Player
import ovh.verbois.shokzfiller.player.PlayerService
import ovh.verbois.shokzfiller.queue.Recipe
import ovh.verbois.shokzfiller.queue.Transfer
import ovh.verbois.shokzfiller.queue.TransferHistory
import ovh.verbois.shokzfiller.queue.TransferQueue
import ovh.verbois.shokzfiller.search.Regions
import ovh.verbois.shokzfiller.search.YouTubeMusic
import ovh.verbois.shokzfiller.ui.Books
import ovh.verbois.shokzfiller.ui.Browser
import ovh.verbois.shokzfiller.ui.Files
import ovh.verbois.shokzfiller.update.GithubReleases
import ovh.verbois.shokzfiller.update.Installer
import ovh.verbois.shokzfiller.update.UpdateController

class ShokzApp : Application() {
    val scope = safeScope { this }
    val settings by lazy { Settings(getSharedPreferences("settings", MODE_PRIVATE)) }
    private val tree = MutableStateFlow<Uri?>(null)
    val folderUri = tree.asStateFlow()
    private val account = MutableStateFlow<Audiobookshelf?>(null)
    val connection = account.asStateFlow()
    private val session = MutableStateFlow<String?>(null)
    /** The YouTube cookies of the signed-in account, or null. */
    val youtubeCookies = session.asStateFlow()
    private val detected = MutableStateFlow<String?>(null)

    val music by lazy { YouTubeMusic({ session.value }, SongCache(File(cacheDir, "songs.json"))) }
    val engine by lazy { YtDlpEngine(this) { session.value } }
    val journal by lazy { Journal(File(filesDir, "transfers.json")) }
    private val work by lazy { File(cacheDir, "work") }
    val queue by lazy {
        TransferQueue(
            ::folder, work, scope, DeviceCopier(journal),
            history = TransferHistory(File(filesDir, "transfer-history.json")),
            describeError = { it.displayMessage(this) },
        )
    }
    val charts by lazy { ChartCache(File(cacheDir, "charts.json")) }
    val playlists by lazy { PlaylistCache(File(filesDir, "playlists.json")) }
    val covers by lazy { CoverStore(File(cacheDir, "covers")) }
    val voices by lazy { VoiceStore(File(noBackupFilesDir, "voices")) }
    val speech by lazy { PiperSpeech(voices, engine.ffmpeg(), File(cacheDir, "speech")) }
    val player by lazy { Player(this, scope) { PlayerService.start(this) } }
    val updates by lazy {
        val abi = Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" || it == "x86_64" } ?: "arm64-v8a"
        UpdateController(
            GithubReleases(abi), BuildConfig.VERSION_NAME, File(cacheDir, "updates"),
            { Installer.install(this, it) }, scope)
    }

    private val bookFolders = BookFolders()
    val browser by lazy { Browser(this) }
    val books by lazy { Books(this) }
    val files by lazy { Files(this) }

    override fun onCreate() {
        super.onCreate()
        tree.value = settings.value("tree")?.toUri()
        account.value = settings.bookConnection()?.let(::bookClient)
        session.value = settings.value("youtube")
        cleanWork()
    }

    /** Brings yt-dlp up to date; without a network, the one already there goes on serving. */
    fun refreshEngine() {
        scope.launch {
            try {
                engine.update()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ShokzApp", "yt-dlp was not updated", e)
            }
        }
    }

    /** Leftovers of a killed process, except the sources of copies that can still be resumed. */
    private fun cleanWork() {
        val kept = journal.all().mapNotNull { File(it.source).parentFile?.path }.toSet()
        work.listFiles()?.filter { it.path !in kept }?.forEach { it.deleteRecursively() }
        File(cacheDir, "listen").deleteRecursively()
    }

    fun folder(): SafFolder? = tree.value?.let { SafFolder(this, it) }

    fun chooseFolder(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
            Log.w("ShokzApp", "The folder was not granted", e)
            files.message = getString(R.string.the_operation_failed)
            return
        }
        settings.put("tree", uri.toString())
        tree.value = uri
        files.home()
    }

    fun signIn(cookies: String) {
        playlists.clear()
        settings.put("youtube", cookies)
        session.value = cookies
        browser.accountChanged()
    }

    fun signOut() {
        playlists.clear()
        settings.put("youtube", null as String?)
        session.value = null
        android.webkit.CookieManager.getInstance().removeAllCookies(null)
        browser.accountChanged()
    }

    /** Audiobookshelf tokens are stored together in the application's private preferences. */
    @Synchronized
    fun connect(connection: Connection?) {
        settings.saveBookConnection(connection)
        account.value = connection?.let(::bookClient)
        books.reset()
        // Covers of another account must not stay on the phone.
        covers.clear()
    }

    private fun bookClient(connection: Connection) = Audiobookshelf(connection, ::saveBookRefresh)

    @Synchronized
    private fun saveBookRefresh(client: Audiobookshelf, connection: Connection) {
        if (account.value === client) settings.saveBookConnection(connection)
    }

    /** The chart country: the one chosen, else the connection's, else the phone's. */
    suspend fun region(): String {
        settings.config.value.region.ifEmpty { null }?.let { return it }
        detected.value?.let { return it }
        val found = runCatching { music.detectRegion() }.getOrDefault("")
        if (found.isNotEmpty()) {
            detected.value = found
            return found
        }
        return Regions.default(java.util.Locale.getDefault().country)
    }

    private fun sameAudioYoutube() = settings.config.value.sameAudioYoutube

    fun recipe(track: Track): Recipe = engine.recipe(track, ::sameAudioYoutube)

    /** Folders at the root of the headset that the user may send to. */
    suspend fun deviceFolders(): List<String> =
        withContext(Dispatchers.IO) {
            folder()?.list().orEmpty()
                .filter { it.isFolder && !SystemEntries.isSystem(it.name) }
                .map { it.name }
                .sortedBy { it.lowercase() }
        }

    /** Sends [tracks] to [destination] (null: the root), numbered after what is already there. */
    suspend fun send(tracks: List<Track>, destination: String?) {
        val names =
            withContext(Dispatchers.IO) {
                val root = folder() ?: throw IOException(getString(R.string.choose_the_headset_folder_first))
                root.path(destination, create = false)?.names().orEmpty()
            }
        val first = maxOf(Order.next(names), queue.reserved(destination))
        queue.add(
            tracks.mapIndexed { i, track ->
                Transfer(
                    sourceId = track.videoId,
                    title = track.title,
                    subtitle = track.artist,
                    fileName = Order.name(first + i, 999, "${track.artist} - ${track.title}"),
                    recipe = recipe(track),
                    position = first + i,
                )
            },
            destination,
        )
    }

    /** Sends each book to its own "Author - Title" folder, never into another book's. */
    suspend fun export(books: List<Audiobook>, server: Audiobookshelf) {
        val config = settings.config.value
        val exporter = BookExport(server, engine.ffmpeg(), speech, File(cacheDir, "work/books"))
        for (listed in books) {
            val book = server.book(listed.id)
            val transfers = exporter.transfers(book, config.books) { settings.config.value.sameAudioBooks }
            val folder =
                withContext(Dispatchers.IO) {
                    val root = folder() ?: throw IOException(getString(R.string.choose_the_headset_folder_first))
                    bookFolders.choose(root, book)
                }
            queue.add(transfers, folder)
        }
    }

    /** Adds audio files of the phone to [destination]; compliant MP3s are copied untouched. */
    fun import(uris: List<Uri>, destination: String?) {
        queue.add(
            uris.map { uri ->
                val name = displayName(uri)
                val stem = name.substringBeforeLast('.')
                Transfer(
                    sourceId = "file:$uri",
                    title = stem,
                    subtitle = getString(R.string.local_file),
                    fileName = Naming.sanitize(stem, 220) + ".mp3",
                    recipe =
                        LocalImport(engine.ffmpeg(), { settings.config.value.sameAudioLocal }) {
                            contentResolver.openInputStream(uri) ?: throw IOException(getString(R.string.could_not_read, name))
                        },
                )
            },
            destination,
        )
    }

    private fun displayName(uri: Uri): String =
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "audio"

    /** Copies interrupted earlier, only on request. Returns how many could be queued. */
    suspend fun resumeCopies(): Int {
        val pending =
            withContext(Dispatchers.IO) {
                val root = folder() ?: throw IOException(getString(R.string.choose_the_headset_folder_first))
                val paths = HashMap<String, String?>()
                fun visit(folder: ovh.verbois.shokzfiller.device.DeviceFolder, path: String?, depth: Int) {
                    paths[folder.key] = path
                    if (depth == 0) return
                    folder.list().filter { it.isFolder && !SystemEntries.isSystem(it.name) }.forEach { entry ->
                        folder.folder(entry.name, false)?.let {
                            visit(it, if (path == null) entry.name else "$path/${entry.name}", depth - 1)
                        }
                    }
                }
                visit(root, null, 3)
                journal.all().filter { it.folder in paths && File(it.source).isFile }.map { it to paths[it.folder] }
            }
        for ((partial, path) in pending) {
            val source = File(partial.source)
            queue.add(
                listOf(
                    Transfer(
                        sourceId = "resume:${partial.partial}",
                        title = partial.name.removeSuffix(".mp3"),
                        subtitle = getString(R.string.interrupted_copy),
                        fileName = partial.name,
                        recipe =
                            object : Recipe {
                                override suspend fun download(workDir: File, progress: (Float) -> Unit) = source

                                override suspend fun convert(downloaded: File, workDir: File) = downloaded
                            },
                    )),
                path,
            )
        }
        return pending.size
    }
}
