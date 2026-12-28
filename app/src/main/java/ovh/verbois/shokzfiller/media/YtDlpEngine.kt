package ovh.verbois.shokzfiller.media

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ovh.verbois.shokzfiller.BuildConfig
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

    /** The last way of asking YouTube that worked. */
    @Volatile private var preferred = 0

    suspend fun init() =
        initLock.withLock {
            if (ready) return@withLock
            withContext(Dispatchers.IO) {
                discardOutdatedYtDlp()
                YoutubeDL.getInstance().init(context)
                FFmpeg.getInstance().init(context)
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

    /** Fetches the latest yt-dlp release; YouTube changes often. Returns its version. */
    suspend fun update(): String {
        init()
        return runInterruptible(Dispatchers.IO) {
            YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel._STABLE)
            version()
        }
    }

    fun version(): String = YoutubeDL.getInstance().versionName(context) ?: BuildConfig.YTDLP_VERSION

    /** The library only unpacks yt-dlp once: force it again when the APK ships another version. */
    private fun discardOutdatedYtDlp() {
        val preferences = context.getSharedPreferences("engine", Context.MODE_PRIVATE)
        if (preferences.getString("ytdlp", null) == BuildConfig.YTDLP_VERSION) return
        File(context.noBackupFilesDir, "youtubedl-android/yt-dlp").deleteRecursively()
        preferences.edit().putString("ytdlp", BuildConfig.YTDLP_VERSION).apply()
    }

    /** A YouTube Music song: downloaded as it is, then converted and tagged. */
    fun recipe(track: Track, channels: () -> Int): Recipe =
        object : Recipe {
            override suspend fun download(workDir: File, progress: (Float) -> Unit) =
                this@YtDlpEngine.download(track, workDir, progress)

            override suspend fun convert(downloaded: File, workDir: File): File {
                val channelCount = channels()
                val converted = File(workDir, "converted.mp3")
                ffmpeg().run(listOf("-i", downloaded.path, "-map", "0:a:0") + Ffmpeg.target(channelCount) + converted.path)
                return withContext(Dispatchers.IO) {
                    val tagged = File(workDir, "tagged.mp3")
                    Id3.write(converted, tagged, Tags(track.title, track.artist, track.videoId, track.album))
                    Mp3.validate(tagged, channelCount)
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
            return IOException("YouTube refused this download. Connect your account or update the engine in Settings.")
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
