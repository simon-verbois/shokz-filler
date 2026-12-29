package ovh.verbois.shokzfiller.media

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Runs the ffmpeg shipped in the APK. Cancelling the coroutine kills the process. */
fun interface Ffmpeg {
    suspend fun run(arguments: List<String>)

    companion object {
        /** The only format written to the headset. */
        fun target(sameAudio: Boolean, audioFilter: String? = null): List<String> = buildList {
            val filters = listOfNotNull(audioFilter, MATCHED_CHANNELS.takeIf { sameAudio })
            if (filters.isNotEmpty()) addAll(listOf("-af", filters.joinToString(",")))
            addAll(listOf("-vn", "-codec:a", "libmp3lame", "-b:a", "192k", "-ar", "44100", "-ac", "2",
                "-id3v2_version", "3"))
        }

        // Normalize the downmix weights and leave headroom for MP3 encoding before duplicating.
        private const val MATCHED_CHANNELS =
            "aresample=44100:out_chlayout=mono:out_sample_fmt=fltp:rematrix_maxval=1," +
                "pan=stereo|c0=0.8*c0|c1=0.8*c0"
    }
}

class ProcessFfmpeg(
    private val binary: () -> File,
    private val libraries: () -> List<File>,
    private val temporary: File,
) : Ffmpeg {
    override suspend fun run(arguments: List<String>) =
        runInterruptible(Dispatchers.IO) {
            temporary.mkdirs()
            val errors = File.createTempFile("ffmpeg", ".log", temporary)
            val command = listOf(binary().path, "-nostdin", "-loglevel", "error", "-y") + arguments
            val builder = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(errors)
            builder.environment()["LD_LIBRARY_PATH"] = libraries().joinToString(":") { it.path }
            val process = builder.start()
            try {
                if (process.waitFor() != 0) {
                    val detail = errors.readLines().lastOrNull { it.isNotBlank() }.orEmpty()
                    throw IOException("ffmpeg failed: ${detail.takeLast(300)}")
                }
            } finally {
                process.destroy()
                errors.delete()
            }
        }
}
