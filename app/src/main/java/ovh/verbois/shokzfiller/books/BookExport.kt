package ovh.verbois.shokzfiller.books

import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ovh.verbois.shokzfiller.core.Audiobook
import ovh.verbois.shokzfiller.core.Audiobooks
import ovh.verbois.shokzfiller.core.BookOptions
import ovh.verbois.shokzfiller.core.ExportPart
import ovh.verbois.shokzfiller.core.Id3
import ovh.verbois.shokzfiller.core.Mp3
import ovh.verbois.shokzfiller.core.Tags
import ovh.verbois.shokzfiller.core.Voices
import ovh.verbois.shokzfiller.media.Ffmpeg
import ovh.verbois.shokzfiller.media.Speech
import ovh.verbois.shokzfiller.queue.Recipe
import ovh.verbois.shokzfiller.queue.Transfer

/** A book becomes one folder holding one numbered MP3 per chapter. */
class BookExport(
    private val server: BookServer,
    private val ffmpeg: Ffmpeg,
    private val speech: Speech,
    private val sources: File,
) {
    fun transfers(
        book: Audiobook,
        options: BookOptions,
        sameAudio: () -> Boolean,
    ): List<Transfer> {
        options.validate()
        val parts = Audiobooks.plan(book)
        // Source files are shared by chapters and by retries: kept until the last one is made.
        val folder = File(sources, key(book.id))
        val downloading = Mutex()
        val made = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
        return parts.map { part ->
            val recipe =
                object : Recipe {
                    override suspend fun download(workDir: File, progress: (Float) -> Unit): File {
                        part.segments.forEachIndexed { i, segment ->
                            downloading.withLock {
                                val file = File(folder, "source-${segment.sourceIndex}")
                                if (!file.isFile) {
                                    server.download(book.sources.first { it.index == segment.sourceIndex }, file) {
                                        progress((i + it) / part.segments.size)
                                    }
                                }
                            }
                        }
                        return folder
                    }

                    override suspend fun convert(downloaded: File, workDir: File): File {
                        val output = render(book, part, downloaded, options, sameAudio(), workDir)
                        made.add(part.number)
                        withContext(Dispatchers.IO) { release(folder, parts, made) }
                        return output
                    }
                }
            Transfer(
                sourceId = sourceId(book.id, part, options),
                title = part.title,
                subtitle = "${book.title} · ${part.number}/${part.total}",
                fileName = part.filename,
                recipe = recipe,
                position = part.number,
            )
        }
    }

    private fun release(folder: File, parts: List<ExportPart>, made: Set<Int>) {
        val needed = parts.filter { it.number !in made }.flatMap { p -> p.segments.map { it.sourceIndex } }.toSet()
        folder.listFiles()?.forEach {
            if (it.name.removePrefix("source-").toIntOrNull()?.let { index -> index !in needed } == true) it.delete()
        }
        if (needed.isEmpty()) folder.delete()
    }

    private suspend fun render(
        book: Audiobook,
        part: ExportPart,
        sources: File,
        options: BookOptions,
        sameAudio: Boolean,
        workDir: File,
    ): File {
        val pieces = mutableListOf<File>()
        val made = File(workDir, "part").apply { mkdirs() }
        val text = options.text(part.number, book.title, book.author, part.title)
        if (text.isNotEmpty()) {
            val wave = File(made, "intro.wav")
            speech.synthesize(text, Voices.of(options.voice), options.rate, wave)
            pieces += encode(listOf("-i", wave.path), sameAudio, File(made, "intro.mp3"), audioFilter = "apad=pad_dur=1.5")
            wave.delete()
        }
        part.segments.forEachIndexed { i, segment ->
            val input =
                listOf("-ss", seconds(segment.offset), "-t", seconds(segment.duration),
                    "-i", File(sources, "source-${segment.sourceIndex}").path,
                    "-map", "0:a:0", "-map_metadata", "-1", "-map_chapters", "-1")
            pieces += encode(input, sameAudio, File(made, "segment-$i.mp3"))
        }
        val joined =
            if (pieces.size == 1) {
                pieces.first()
            } else {
                // Fixed basenames: nothing from the server enters the concat list.
                val list = File(made, "concat.txt")
                list.writeText(pieces.joinToString("") { "file '${it.name}'\n" })
                File(made, "joined.mp3").also {
                    ffmpeg.run(
                        listOf("-f", "concat", "-safe", "1", "-i", list.path, "-map_metadata", "-1",
                            "-codec:a", "copy", it.path))
                }
            }
        val output = File(workDir, "part.mp3")
        withContext(Dispatchers.IO) {
            val tags =
                Tags(part.title, book.author, sourceId(book.id, part, options), book.title,
                    part.number, part.total, audiobook = true)
            Id3.write(joined, output, tags)
            Mp3.validate(output)
            made.deleteRecursively()
        }
        return output
    }

    private suspend fun encode(
        input: List<String>,
        sameAudio: Boolean,
        output: File,
        audioFilter: String? = null,
    ): File {
        ffmpeg.run(input + Ffmpeg.target(sameAudio, audioFilter) + output.path)
        return output
    }

    private fun seconds(value: Double) = String.format(Locale.ROOT, "%.6f", value)

    companion object {
        private fun key(value: String) =
            MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).take(12)
                .joinToString("") { "%02x".format(it) }

        /** The same chapter with another announcement is another file. */
        fun sourceId(book: String, part: ExportPart, options: BookOptions): String {
            val text = options.text(part.number, "b", "a", part.title)
            val spoken = if (text.isEmpty()) "" else listOf(options.template, options.chapterTemplate,
                options.voice, options.rate, options.announce, options.announceChapters).joinToString("|")
            return "audiobook:$book:${part.number}:" + key(spoken)
        }
    }
}
