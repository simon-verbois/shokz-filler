package ovh.verbois.shokzfiller.core

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

data class AudioSource(
    val index: Int,
    val filename: String,
    val path: String,
    val duration: Double,
    val size: Long = 0,
)

data class Chapter(val title: String, val start: Double)

data class Audiobook(
    val id: String,
    val title: String,
    val author: String = "",
    val duration: Double = 0.0,
    val sources: List<AudioSource> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
) {
    val folderName: String get() = Naming.sanitize(if (author.isEmpty()) title else "$author - $title", 80)
}

data class Segment(val sourceIndex: Int, val offset: Double, val duration: Double)

data class ExportPart(val number: Int, val total: Int, val title: String, val segments: List<Segment>) {
    val filename: String get() = Order.name(number, total, title)
}

/** Port of the desktop `audiobook_models.py`. */
object Audiobooks {
    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).map(::getJSONObject)

    fun parse(data: JSONObject): Audiobook {
        val media = data.optJSONObject("media") ?: JSONObject()
        val metadata = media.optJSONObject("metadata") ?: JSONObject()
        val id = data.getString("id")
        val author =
            metadata.optString("authorName").ifEmpty {
                metadata.optJSONArray("authors").objects().joinToString(", ") { it.optString("name") }
            }
        val libraryFiles =
            data.optJSONArray("libraryFiles").objects().associateBy {
                it.optJSONObject("metadata")?.optString("relPath").orEmpty()
            }
        val audioFiles = media.optJSONArray("audioFiles").objects()
        val tracks =
            media.optJSONArray("tracks")?.objects()
                ?: audioFiles.filter { !it.optBoolean("exclude") }
        val sources =
            tracks.mapIndexedNotNull { ordinal, entry ->
                val meta = entry.optJSONObject("metadata") ?: JSONObject()
                val relPath = meta.optString("relPath").ifEmpty { meta.optString("filename") }
                val ino =
                    libraryFiles[relPath]?.optString("ino").orEmpty()
                        .ifEmpty { entry.optString("ino") }
                        .ifEmpty {
                            audioFiles
                                .firstOrNull { it.optJSONObject("metadata")?.optString("relPath") == relPath }
                                ?.optString("ino")
                                .orEmpty()
                        }
                val path =
                    if (ino.isNotEmpty()) "/api/items/${encode(id)}/file/${encode(ino)}/download"
                    else entry.optString("contentUrl")
                val index = entry.optInt("index", ordinal + 1)
                if (index < 0 || entry.optBoolean("exclude")) return@mapIndexedNotNull null
                val duration = entry.optDouble("duration", 0.0)
                require(path.isNotEmpty() && duration > 0) {
                    "This audiobook has a missing audio file or duration; rescan it on the server"
                }
                val filename = meta.optString("filename").ifEmpty { "Track ${ordinal + 1}" }
                AudioSource(index, filename, path, duration, meta.optLong("size"))
            }
        val chapters =
            media.optJSONArray("chapters").objects().mapIndexed { i, chapter ->
                Chapter(chapter.optString("title").ifEmpty { "Chapter ${i + 1}" }, chapter.optDouble("start", -1.0))
            }
        return Audiobook(
            id,
            metadata.optString("title").ifEmpty { "Untitled audiobook" },
            author,
            sources.sumOf { it.duration }.takeIf { it > 0 } ?: media.optDouble("duration", 0.0),
            sources.sortedBy { it.index },
            chapters,
        )
    }

    private fun encode(value: String) = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** One part per chapter when the book has at least two, else one per server file. */
    fun plan(book: Audiobook): List<ExportPart> {
        val sources = book.sources.sortedBy { it.index }
        require(sources.isNotEmpty()) { "This book has no audio file" }
        require(sources.map { it.index }.toSet().size == sources.size) { "Ambiguous track order" }
        return byChapter(book, sources)
            ?: sources.mapIndexed { i, source ->
                ExportPart(i + 1, sources.size, source.filename.substringBeforeLast('.'),
                    listOf(Segment(source.index, 0.0, source.duration)))
            }
    }

    /** Cuts at chapter starts only, so gaps or drifting end times never lose or repeat audio. */
    private fun byChapter(book: Audiobook, sources: List<AudioSource>): List<ExportPart>? {
        val total = sources.sumOf { it.duration }
        val chapters = mutableListOf<Chapter>()
        for (chapter in book.chapters.filter { it.start.isFinite() && it.start < total }.sortedBy { it.start }) {
            if (chapters.isEmpty() || chapter.start - maxOf(chapters.last().start, 0.0) > 0.001) {
                chapters.add(chapter)
            }
        }
        if (chapters.size < 2) return null
        var cursor = 0.0
        val starts = sources.map { source -> (source to cursor).also { cursor += source.duration } }
        val boundaries =
            listOf(0.0) +
                chapters.drop(1).map { chapter ->
                    val edge = starts.map { it.second }.minBy { abs(it - chapter.start) }
                    if (abs(edge - chapter.start) <= 0.05) edge else chapter.start
                } + total
        return chapters.mapIndexed { i, chapter ->
            val start = boundaries[i]
            val end = boundaries[i + 1]
            val segments =
                starts.mapNotNull { (source, begin) ->
                    val low = maxOf(start, begin)
                    val high = minOf(end, begin + source.duration)
                    if (high > low) Segment(source.index, low - begin, high - low) else null
                }
            if (end <= start || segments.isEmpty()) return null
            ExportPart(i + 1, chapters.size, chapter.title, segments)
        }
    }
}
