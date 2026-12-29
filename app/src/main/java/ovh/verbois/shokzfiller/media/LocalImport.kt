package ovh.verbois.shokzfiller.media

import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ovh.verbois.shokzfiller.core.Mp3
import ovh.verbois.shokzfiller.queue.Recipe

/** A local audio file made into the target MP3. One already compliant is copied untouched. */
class LocalImport(
    private val ffmpeg: Ffmpeg,
    private val sameAudio: () -> Boolean,
    private val open: () -> InputStream,
) : Recipe {
    override suspend fun download(workDir: File, progress: (Float) -> Unit): File {
        val source = File(workDir, "import.source")
        withContext(Dispatchers.IO) {
            workDir.mkdirs()
            open().use { input ->
                source.outputStream().use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
        }
        return source
    }

    override suspend fun convert(downloaded: File, workDir: File): File {
        val matchChannels = sameAudio()
        val canCopy = !matchChannels && withContext(Dispatchers.IO) {
            runCatching { Mp3.validate(downloaded) }.isSuccess
        }
        if (canCopy) {
            return downloaded
        }
        val converted = File(workDir, "import.mp3")
        ffmpeg.run(listOf("-i", downloaded.path, "-map", "0:a:0") + Ffmpeg.target(matchChannels) + converted.path)
        withContext(Dispatchers.IO) { Mp3.validate(converted) }
        downloaded.delete()
        return converted
    }
}
