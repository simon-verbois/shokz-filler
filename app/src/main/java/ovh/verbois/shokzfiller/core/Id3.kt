package ovh.verbois.shokzfiller.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** The fields the application writes. [sourceId] is how a file already on the headset is recognised. */
data class Tags(
    val title: String,
    val artist: String,
    val sourceId: String,
    val album: String = "",
    val number: Int = 0,
    val total: Int = 0,
    val audiobook: Boolean = false,
)

/** Writes ID3v2.3 tags and reads back the source identity, like the desktop `metadata.py`. */
object Id3 {
    const val SOURCE = "SHOKZ_FILLER_SOURCE_ID"
    private const val MAX_READ = 2 * 1024 * 1024

    fun tag(tags: Tags): ByteArray {
        val frames = ByteArrayOutputStream()
        fun frame(id: String, body: ByteArray) {
            frames.write(id.toByteArray(Charsets.US_ASCII))
            frames.write(bigEndian(body.size))
            frames.write(byteArrayOf(0, 0))
            frames.write(body)
        }
        fun utf16(value: String) = byteArrayOf(-1, -2) + value.toByteArray(Charsets.UTF_16LE)
        fun text(id: String, value: String) {
            if (value.isNotEmpty()) frame(id, byteArrayOf(1) + utf16(value))
        }
        text("TIT2", tags.title)
        text("TPE1", tags.artist)
        text("TALB", tags.album)
        if (tags.number > 0) text("TRCK", "${tags.number}/${tags.total}")
        if (tags.audiobook) {
            text("TPOS", "1/1")
            text("TCON", "Audiobook")
        }
        frame("TXXX", byteArrayOf(1) + utf16(SOURCE) + byteArrayOf(0, 0) + utf16(tags.sourceId))
        val body = frames.toByteArray()
        val size = ByteArray(4) { (body.size shr (7 * (3 - it)) and 0x7f).toByte() }
        return "ID3".toByteArray() + byteArrayOf(3, 0, 0) + size + body
    }

    /** Length of the ID3v2 tag that starts [header], or 0. */
    fun tagLength(header: ByteArray): Int {
        if (header.size < 10 || String(header, 0, 3, Charsets.US_ASCII) != "ID3") return 0
        val size = (6..9).fold(0) { total, i -> total shl 7 or (header[i].toInt() and 0x7f) }
        val footer = if (header[5].toInt() and 0x10 != 0) 10 else 0
        return 10 + size + footer
    }

    /** Replaces any tag of [source] with [tags] in [target]. */
    fun write(source: File, target: File, tags: Tags) {
        source.inputStream().use { input ->
            val header = ByteArray(10)
            val read = readFully(input, header)
            val skip = if (read == 10) tagLength(header) else 0
            target.outputStream().use { output ->
                output.write(tag(tags))
                if (skip == 0) {
                    output.write(header, 0, read)
                } else {
                    var remaining = (skip - read).toLong()
                    while (remaining > 0) {
                        val skipped = input.skip(remaining)
                        check(skipped > 0) { "Truncated ID3 tag" }
                        remaining -= skipped
                    }
                }
                input.copyTo(output)
            }
        }
    }

    /** The source identity recorded in an MP3, or "". Reads only the tag at the start. */
    fun sourceId(input: InputStream): String {
        val header = ByteArray(10)
        if (readFully(input, header) != 10) return ""
        val length = tagLength(header) - 10
        val version = header[3].toInt()
        if (length <= 0 || version !in 3..4) return ""
        val body = ByteArray(minOf(length, MAX_READ))
        val size = readFully(input, body)
        var at = 0
        while (at + 10 <= size && body[at] != 0.toByte()) {
            val id = String(body, at, 4, Charsets.US_ASCII)
            val shift = if (version == 4) 7 else 8
            val count = (4..7).fold(0) { total, i -> total shl shift or (body[at + i].toInt() and 0xff) }
            if (count <= 0 || at + 10 + count > size) break
            if (id == "TXXX") {
                val (description, value) = userText(body, at + 10, count)
                if (description == SOURCE) return value
            }
            at += 10 + count
        }
        return ""
    }

    private fun userText(body: ByteArray, start: Int, count: Int): Pair<String, String> {
        val charset =
            when (body[start].toInt()) {
                1 -> Charsets.UTF_16
                2 -> Charsets.UTF_16BE
                3 -> Charsets.UTF_8
                else -> Charsets.ISO_8859_1
            }
        val text = String(body, start + 1, count - 1, charset)
        // Both strings may carry their own byte order mark.
        val parts = text.split('\u0000').map { it.trim('\uFEFF') }
        return parts.getOrElse(0) { "" } to parts.getOrElse(1) { "" }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var read = 0
        while (read < buffer.size) {
            val count = input.read(buffer, read, buffer.size - read)
            if (count < 0) break
            read += count
        }
        return read
    }

    private fun bigEndian(value: Int) = ByteArray(4) { (value shr (8 * (3 - it))).toByte() }
}
