package ovh.verbois.shokzfiller.media

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import ovh.verbois.shokzfiller.BuildConfig
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.core.Id3
import ovh.verbois.shokzfiller.core.Mp3
import ovh.verbois.shokzfiller.core.Tags
import ovh.verbois.shokzfiller.core.Track
import ovh.verbois.shokzfiller.queue.Recipe

/** yt-dlp, ffmpeg and QuickJS shipped inside the APK by youtubedl-android. */
class YtDlpEngine(
    private val context: Context,
    private val cookies: () -> String? = { null },
) {
    private val initLock = Mutex()
    private var ready = false
    private val updating = Mutex()
    private val downloading = AtomicInteger()

    /** The last way of asking YouTube that worked. */
    @Volatile private var preferred = 0

    suspend fun init() =
        initLock.withLock {
            if (ready) return@withLock
            withContext(Dispatchers.IO) {
                discardOutdatedYtDlp()
                YoutubeDL.getInstance().init(context)
                FFmpeg.getInstance().init(context)
                restoreYtDlp()
            }
            ready = true
        }

    fun ffmpeg(): Ffmpeg {
        val packages = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val process =
            ProcessFfmpeg(
                { File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so") },
                { listOf(File(packages, "ffmpeg/usr/lib"), File(packages, "python/usr/lib")) },
                File(context.cacheDir, "ffmpeg"),
            )
        return Ffmpeg { arguments ->
            init()
            process.run(arguments)
        }
    }

    /**
     * Fetches the latest yt-dlp release; YouTube changes often. Nothing is replaced under a
     * download that is already running: the next launch will do it.
     */
    suspend fun update() {
        init()
        updating.withLock {
            if (downloading.get() > 0) return
            try {
                runInterruptible(Dispatchers.IO) {
                    YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel._STABLE)
                }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { restoreYtDlp() }
            }
        }
    }

    /** The library only unpacks yt-dlp once: force it again when the APK ships another version. */
    private fun discardOutdatedYtDlp() {
        val preferences = context.getSharedPreferences("engine", Context.MODE_PRIVATE)
        if (preferences.getString("ytdlp", null) == BuildConfig.YTDLP_VERSION) return
        File(context.noBackupFilesDir, "youtubedl-android/yt-dlp").deleteRecursively()
        preferences.edit().putString("ytdlp", BuildConfig.YTDLP_VERSION).apply()
    }

    /**
     * An app killed, or a phone switched off, while yt-dlp was being written leaves it empty or cut:
     * it then runs, does nothing and reports success. Put the one of the APK back.
     */
    @Synchronized
    private fun restoreYtDlp() {
        val folder = File(context.noBackupFilesDir, "youtubedl-android/yt-dlp")
        val script = File(folder, "yt-dlp")
        if (isWholeZip(script)) return
        folder.mkdirs()
        val part = File(folder, "yt-dlp.part")
        context.resources.openRawResource(R.raw.ytdlp).use { input -> part.outputStream().use(input::copyTo) }
        if (!part.renameTo(script)) throw IOException("Could not restore yt-dlp")
        // So that the next update does not believe the newer version is still there.
        context.getSharedPreferences("youtubedl-android", Context.MODE_PRIVATE).edit()
            .remove("dlpVersion").remove("dlpVersionName").apply()
    }

    /** A YouTube Music song: downloaded as it is, then converted and tagged. */
    fun recipe(track: Track, sameAudio: () -> Boolean): Recipe =
        object : Recipe {
            override suspend fun download(workDir: File, progress: (Float) -> Unit) =
                this@YtDlpEngine.download(track, workDir, progress)

            override suspend fun convert(downloaded: File, workDir: File): File {
                val converted = File(workDir, "converted.mp3")
                ffmpeg().run(listOf("-i", downloaded.path, "-map", "0:a:0") + Ffmpeg.target(sameAudio()) + converted.path)
                return withContext(Dispatchers.IO) {
                    val tagged = File(workDir, "tagged.mp3")
                    Id3.write(converted, tagged, Tags(track.title, track.artist, track.videoId, track.album))
                    Mp3.validate(tagged)
                    converted.delete()
                    downloaded.delete()
                    tagged
                }
            }
        }

    private class Attempt(val client: String?, val format: String, val signedIn: Boolean)

    /** The audio of [track] as YouTube serves it (Opus or AAC). */
    suspend fun download(track: Track, workDir: File, progress: (Float) -> Unit): File {
        init()
        downloading.incrementAndGet()
        try {
            // Let an update under way finish, without hanging on a bad connection.
            withTimeoutOrNull(UPDATE_WAIT) { updating.withLock {} }
            // An update still running is writing the file: leave it alone.
            if (!updating.isLocked) withContext(Dispatchers.IO) { restoreYtDlp() }
            return fetch(track, workDir, progress)
        } finally {
            downloading.decrementAndGet()
        }
    }

    private suspend fun fetch(track: Track, workDir: File, progress: (Float) -> Unit): File {
        workDir.mkdirs()
        val cookie = cookies()
        val order = listOf(preferred) + (ATTEMPTS.indices - preferred)
        var failure: YoutubeDLException? = null
        for (index in order) {
            val attempt = ATTEMPTS[index]
            // Signed in attempts only make sense with an account.
            if (attempt.signedIn && cookie == null) continue
            try {
                val file = execute(track, workDir, attempt, cookie, progress)
                preferred = index
                return file
            } catch (e: YoutubeDLException) {
                failure = e
            }
        }
        throw failure(failure!!)
    }

    private fun failure(e: Exception): IOException {
        val text = e.message.orEmpty()
        if ("not a bot" in text || "Sign in" in text) {
            return IOException("YouTube refused this download. Connect your account, or close and reopen the app.")
        }
        val line = text.lines().lastOrNull { it.startsWith("ERROR:") }
        return IOException(line?.removePrefix("ERROR:")?.trim()?.take(200) ?: "The download failed")
    }

    private suspend fun execute(
        track: Track,
        workDir: File,
        attempt: Attempt,
        cookie: String?,
        progress: (Float) -> Unit,
    ): File {
        workDir.listFiles()?.forEach { it.delete() }
        val request =
            YoutubeDLRequest("https://music.youtube.com/watch?v=${track.videoId}")
                .addOption("--no-playlist")
                .addOption("--no-mtime")
                .addOption("--socket-timeout", "15")
                .addOption("--retries", "2")
                .addOption("--cache-dir", File(context.cacheDir, "yt-dlp").path)
                .addOption("-f", attempt.format)
                .addOption("-o", File(workDir, "source.%(ext)s").path)
        attempt.client?.let { request.addOption("--extractor-args", "youtube:player_client=$it") }
        // The file lives only for this download, in the application's private cache.
        val jar = cookie?.takeIf { attempt.signedIn }?.let { writeCookies(it, File(workDir, "cookies.txt")) }
        jar?.let { request.addOption("--cookies", it.path) }
        val id = UUID.randomUUID().toString()
        try {
            runInterruptible(Dispatchers.IO) {
                try {
                    YoutubeDL.getInstance().execute(request, id) { percent, _, _ ->
                        if (percent >= 0) progress(percent / 100f)
                    }
                } catch (e: InterruptedException) {
                    YoutubeDL.getInstance().destroyProcessById(id)
                    throw e
                }
            }
        } finally {
            jar?.delete()
        }
        return workDir.listFiles()?.firstOrNull { it.name.startsWith("source.") && !it.name.endsWith(".part") }
            ?: throw YoutubeDLException("ERROR: the download produced no file")
    }

    private fun writeCookies(header: String, file: File): File {
        val lines =
            header.split(';').mapNotNull { part ->
                val name = part.substringBefore('=').trim()
                val value = part.substringAfter('=', "").trim()
                if (name.isEmpty() || (name + value).any { it in "\r\n\t" }) null
                else ".youtube.com\tTRUE\t/\tTRUE\t0\t$name\t$value"
            }
        file.writeText("# Netscape HTTP Cookie File\n" + lines.joinToString("\n") + "\n")
        return file
    }

    private companion object {
        const val UPDATE_WAIT = 30_000L

        /**
         * `visionos` answers without running the player's JavaScript, three times faster on a phone;
         * it takes no cookies. The others are fallbacks for what it refuses.
         */
        val ATTEMPTS =
            listOf(
                Attempt("visionos", "bestaudio/best", false),
                Attempt(null, "bestaudio/best", false),
                Attempt(null, "bestaudio/best", true),
                Attempt("web_embedded", "bestaudio/best[height<=360]/best", false),
            )
    }
}

/** Whether [file] is a zip written to its end: yt-dlp is one, and its directory comes last. */
internal fun isWholeZip(file: File): Boolean {
    if (!file.isFile) return false
    RandomAccessFile(file, "r").use { input ->
        // The end record is 22 bytes, possibly followed by a comment of at most 65535.
        val tail = ByteArray(minOf(input.length(), 22L + 65_535).toInt())
        input.seek(input.length() - tail.size)
        input.readFully(tail)
        return (tail.size - 22 downTo 0).any { i ->
            tail[i] == 'P'.code.toByte() && tail[i + 1] == 'K'.code.toByte() && tail[i + 2] == 5.toByte() && tail[i + 3] == 6.toByte() &&
                i + 22 + (tail[i + 20].toInt() and 0xff) + (tail[i + 21].toInt() and 0xff) * 256 == tail.size
        }
    }
}
