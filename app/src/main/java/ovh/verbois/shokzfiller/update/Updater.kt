package ovh.verbois.shokzfiller.update

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class Release(val version: String, val notes: String, val url: String, val checksumUrl: String) {
    /** False when the release has no build for this phone. */
    val installable: Boolean get() = url.isNotEmpty()
}

/** "2026.53.1" as a comparable number, as the desktop `version_key`; null when unrecognised. */
fun versionCode(version: String): Int? {
    val parts = version.trim().split('.').map { it.toIntOrNull() ?: return null }
    if (parts.size != 3 || parts.any { it < 0 } || parts[1] > 99 || parts[2] > 9999) return null
    return parts[0] * 1_000_000 + parts[1] * 10_000 + parts[2]
}

const val REPOSITORY = "simon-verbois/shokz-filler-android"

/** Finds newer releases on GitHub and downloads them, verified against their published SHA-256. */
class GithubReleases(
    private val abi: String,
    private val open: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection },
) {
    private fun <T> get(url: String, use: (HttpURLConnection) -> T): T {
        val connection = open(url)
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", "Shokz-Filler")
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            val status = connection.responseCode
            if (status == 404) throw NotPublished()
            if (status != 200) throw IOException("Could not reach GitHub. Check your connection and retry.")
            return use(connection)
        } finally {
            connection.disconnect()
        }
    }

    private class NotPublished : IOException("No release has been published yet")

    /** The latest published release when it is newer than [current]. */
    fun check(current: String): Release? {
        val data =
            try {
                get(LATEST) { JSONObject(it.inputStream.bufferedReader().readText()) }
            } catch (e: NotPublished) {
                return null
            }
        val version = data.optString("tag_name")
        val latest = versionCode(version) ?: throw IOException("GitHub returned an unreadable release.")
        if (latest <= (versionCode(current) ?: 0)) return null
        val assets = data.optJSONArray("assets")
        val urls =
            (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                .associate { it.optString("name") to it.optString("browser_download_url") }
        val name = "Shokz-Filler-android-$abi.apk"
        var url = urls[name].orEmpty()
        var checksum = urls["$name.sha256"].orEmpty()
        if (!url.startsWith(DOWNLOADS) || !checksum.startsWith(DOWNLOADS)) {
            url = ""
            checksum = ""
        }
        return Release(version, data.optString("body"), url, checksum)
    }

    /** Downloads into [folder]; the file exists under its final name only once verified. */
    fun download(release: Release, folder: File, progress: (Float) -> Unit, checkCancelled: () -> Unit = {}): File {
        val expected =
            get(release.checksumUrl) { it.inputStream.bufferedReader().readText() }.trim()
                .split(Regex("\\s+")).first().lowercase()
        if (expected.length != 64) throw IOException("The release checksum is invalid.")
        folder.mkdirs()
        val target = File(folder, "Shokz-Filler-${release.version}.apk")
        if (target.isFile && sha256(target) == expected) return target
        folder.listFiles()?.forEach { it.delete() }
        val staged = File(folder, "update.part")
        try {
            get(release.url) { connection ->
                val total = connection.contentLengthLong
                if (total > 0 && folder.usableSpace < total) throw IOException("Not enough free space for the update")
                var done = 0L
                connection.inputStream.use { input ->
                    staged.outputStream().use { output ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            checkCancelled()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            done += count
                            if (total > 0) progress(done.toFloat() / total)
                        }
                    }
                }
            }
            if (sha256(staged) != expected) throw IOException("The downloaded update is damaged (checksum mismatch).")
            if (!staged.renameTo(target)) throw IOException("Could not save the update.")
            return target
        } finally {
            staged.delete()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val LATEST = "https://api.github.com/repos/$REPOSITORY/releases/latest"
        const val DOWNLOADS = "https://github.com/$REPOSITORY/releases/download/"
    }
}

enum class UpdateStage { Idle, Checking, UpToDate, Available, Downloading, Installing, Failed }

data class UpdateState(
    val stage: UpdateStage = UpdateStage.Idle,
    val release: Release? = null,
    val progress: Float = 0f,
    val message: String = "",
)

/** What the user sees of updates: one instance serves the launch offer and the Settings page. */
class UpdateController(
    private val releases: GithubReleases,
    private val current: String,
    private val folder: File,
    private val install: (File) -> Unit,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutable = MutableStateFlow(UpdateState())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    private val busy get() = mutable.value.stage in setOf(UpdateStage.Checking, UpdateStage.Downloading)

    /** A quiet check (at launch) leaves no trace when it fails. */
    fun check(quiet: Boolean = false) {
        if (busy) return
        mutable.value = UpdateState(UpdateStage.Checking)
        job =
            scope.launch {
                mutable.value =
                    try {
                        val release = withContext(io) { releases.check(current) }
                        if (release == null) UpdateState(UpdateStage.UpToDate)
                        else UpdateState(UpdateStage.Available, release)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (quiet) UpdateState() else UpdateState(UpdateStage.Failed, message = describe(e))
                    }
            }
    }

    /** Only ever on an explicit user request. */
    fun install() {
        val release = mutable.value.release?.takeIf { it.installable } ?: return
        if (busy) return
        mutable.value = UpdateState(UpdateStage.Downloading, release)
        job =
            scope.launch {
                try {
                    withContext(io) {
                        val file =
                            releases.download(release, folder, {
                                mutable.value = UpdateState(UpdateStage.Downloading, release, it)
                            }) { coroutineContext.ensureActive() }
                        mutable.value = UpdateState(UpdateStage.Installing, release, 1f)
                        install(file)
                    }
                } catch (e: CancellationException) {
                    mutable.value = UpdateState(UpdateStage.Available, release)
                    throw e
                } catch (e: Exception) {
                    mutable.value = UpdateState(UpdateStage.Failed, release, message = describe(e))
                }
            }
    }

    /** The outcome reported by the system installer. */
    fun installFailed(message: String) {
        mutable.value = UpdateState(UpdateStage.Failed, mutable.value.release, message = message)
    }

    fun installCancelled() {
        mutable.value = UpdateState(UpdateStage.Available, mutable.value.release)
    }

    fun cancel() {
        job?.cancel()
    }

    private fun describe(e: Exception) = e.message ?: "The update failed"
}
