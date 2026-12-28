package ovh.verbois.shokzfiller.media

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import ovh.verbois.shokzfiller.core.Voice

/**
 * Piper voices are not shipped with the application: each one is fetched when first used, from the
 * sherpa-onnx release, and checked against a pinned SHA-256.
 */
class VoiceStore(private val directory: File) {
    private val lock = Mutex()
    private val downloading = MutableStateFlow<Pair<String, Float>?>(null)
    /** The voice being downloaded and how far it is. */
    val progress = downloading.asStateFlow()

    fun folder(voice: Voice): File = File(directory, voice.model)

    fun installed(voice: Voice): Boolean = File(folder(voice), "${voice.model}.onnx").isFile

    suspend fun ensure(voice: Voice): File =
        lock.withLock {
            val target = folder(voice)
            if (installed(voice)) return@withLock target
            withContext(Dispatchers.IO) {
                directory.mkdirs()
                val archive = File(directory, "${voice.model}.part")
                val unpacked = File(directory, "${voice.model}.unpack")
                try {
                    downloading.value = voice.code to 0f
                    download(voice, archive)
                    unpacked.deleteRecursively()
                    archive.inputStream().use { extract(it, unpacked) { ensureActive() } }
                    target.deleteRecursively()
                    // The archive holds one folder of its own.
                    val content = unpacked.listFiles()?.singleOrNull() ?: unpacked
                    if (!content.renameTo(target)) throw IOException("Could not store the voice")
                } finally {
                    downloading.value = null
                    archive.delete()
                    unpacked.deleteRecursively()
                }
            }
            target
        }

    private suspend fun download(voice: Voice, archive: File) =
        withContext(Dispatchers.IO) {
            val connection = URL("$RELEASE/vits-piper-${voice.model}.tar.bz2").openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            try {
                if (connection.responseCode != 200) {
                    throw IOException("Could not download the voice. Check your connection and retry.")
                }
                if (directory.usableSpace < voice.archiveSize * 3) throw IOException("Not enough free space for the voice")
                val digest = MessageDigest.getInstance("SHA-256")
                var done = 0L
                connection.inputStream.use { input ->
                    archive.outputStream().use { output ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            done += count
                            downloading.value = voice.code to (done.toFloat() / voice.archiveSize).coerceAtMost(1f)
                        }
                    }
                }
                if (digest.digest().joinToString("") { "%02x".format(it) } != voice.sha256) {
                    throw IOException("The downloaded voice is damaged (checksum mismatch)")
                }
            } finally {
                connection.disconnect()
            }
        }

    companion object {
        const val RELEASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models"

        fun extract(input: InputStream, into: File, check: () -> Unit = {}) {
            val root = into.canonicalFile
            TarArchiveInputStream(BZip2CompressorInputStream(input.buffered())).use { tar ->
                while (true) {
                    check()
                    val entry = tar.nextEntry ?: break
                    val target = File(root, entry.name).canonicalFile
                    if (!target.path.startsWith(root.path + File.separator)) {
                        if (target == root) continue
                        throw IOException("Unsafe path in the voice archive")
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else if (entry.isFile) {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { tar.copyTo(it) }
                    }
                }
            }
        }
    }
}

/** Speaks [text] into a WAV file. */
fun interface Speech {
    suspend fun synthesize(text: String, voice: Voice, rate: Int, output: File)
}

/** Offline neural speech, normalized like the desktop (−16 LUFS, stereo, 44.1 kHz) and cached. */
class PiperSpeech(
    private val voices: VoiceStore,
    private val ffmpeg: Ffmpeg,
    private val cache: File,
) : Speech {
    private val lock = Mutex()
    private var loaded: Pair<String, OfflineTts>? = null

    override suspend fun synthesize(text: String, voice: Voice, rate: Int, output: File) {
        require(text.isNotBlank() && rate in 60..120) { "Invalid announcement" }
        val key =
            MessageDigest.getInstance("SHA-256").digest("$ENGINE|${voice.model}|$rate|$text".toByteArray())
                .joinToString("") { "%02x".format(it) }
        val cached = File(cache, "$key.wav")
        if (!cached.isFile) {
            val directory = voices.ensure(voice)
            val raw = File(output.path + ".raw.wav")
            val normalized = File(output.path + ".normalized.wav")
            try {
                lock.withLock { withContext(Dispatchers.Default) { speak(text, voice, directory, rate, raw) } }
                ffmpeg.run(
                    listOf("-i", raw.path, "-af", "aformat=channel_layouts=stereo,loudnorm=I=-16:TP=-1.5:LRA=7",
                        "-ac", "2", "-ar", "44100", "-c:a", "pcm_s16le", normalized.path))
                withContext(Dispatchers.IO) {
                    cache.mkdirs()
                    val partial = File(cache, "$key.part")
                    normalized.copyTo(partial, overwrite = true)
                    if (!partial.renameTo(cached)) throw IOException("Could not cache the announcement")
                }
            } finally {
                raw.delete()
                normalized.delete()
            }
        }
        withContext(Dispatchers.IO) { cached.copyTo(output, overwrite = true) }
    }

    private fun speak(text: String, voice: Voice, directory: File, rate: Int, output: File) {
        // Piper uses duration scaling: 95% speed means a length scale of 100 / 95.
        val key = "${voice.model}/$rate"
        val engine =
            loaded?.takeIf { it.first == key }?.second
                ?: run {
                    loaded?.second?.release()
                    loaded = null
                    OfflineTts(
                            null,
                            OfflineTtsConfig(
                                model =
                                    OfflineTtsModelConfig(
                                        vits =
                                            OfflineTtsVitsModelConfig(
                                                model = File(directory, "${voice.model}.onnx").path,
                                                tokens = File(directory, "tokens.txt").path,
                                                dataDir = File(directory, "espeak-ng-data").path,
                                                lengthScale = 100f / rate,
                                            ),
                                        numThreads = 4,
                                    )),
                        )
                        .also { loaded = key to it }
                }
        val audio = engine.generate(text, 0, 1f)
        if (audio.samples.isEmpty() || !audio.save(output.path)) throw IOException("The announcement could not be spoken")
    }

    private companion object {
        const val ENGINE = "piper-sherpa-1.13.8-loudnorm-16"
    }
}
