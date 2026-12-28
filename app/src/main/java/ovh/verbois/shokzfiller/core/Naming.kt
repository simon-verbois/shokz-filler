package ovh.verbois.shokzfiller.core

import java.text.Normalizer
import java.util.Locale

/** Port of the desktop `naming.py`, so both applications name files on the headset alike. */
object Naming {
    // Android uses ICU regexes: keep to syntax it shares with the JVM.
    private val special = Regex("[^\\p{L}\\p{N}_\\s\\p{Z}-]+")
    private val space = Regex("[\\s\\p{Z}]+")
    private val reserved =
        setOf("CON", "PRN", "AUX", "NUL") + (1..9).flatMap { listOf("COM$it", "LPT$it") }

    fun sanitize(value: String, maxBytes: Int = 180): String {
        var name = Normalizer.normalize(value, Normalizer.Form.NFC)
        name = space.replace(special.replace(name, ""), " ").trim()
        if (name.none { it.isLetterOrDigit() }) name = "Untitled"
        if (name.uppercase(Locale.ROOT) in reserved) name = "_$name"
        while (name.toByteArray().size > maxBytes) {
            name = name.dropLast(if (name.last().isLowSurrogate()) 2 else 1).trimEnd(' ', '.')
        }
        return name.ifEmpty { "Untitled" }
    }

    fun trackFilename(artist: String, title: String): String =
        sanitize("$artist - $title", 220) + ".mp3"

    /** The first of `name.mp3`, `name 2.mp3`… not taken; FAT names are case-insensitive. */
    fun freeName(name: String, existing: Collection<String>): String {
        val taken = existing.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        if (name.lowercase(Locale.ROOT) !in taken) return name
        val stem = name.substringBeforeLast('.')
        val suffix = name.substring(stem.length)
        return (2..9999).map { "$stem $it$suffix" }.first { it.lowercase(Locale.ROOT) !in taken }
    }
}

/** Playback order, as the desktop `playback_order.py`: zero-padded prefixes, copied in order. */
object Order {
    private val prefix = Regex("^(\\d{1,6}) - ")

    /** `position` is 1-based; the prefix is wide enough for `total` so names sort in playback order. */
    fun name(position: Int, total: Int, title: String): String {
        val width = maxOf(2, maxOf(total, position).toString().length)
        return position.toString().padStart(width, '0') + " - " + Naming.sanitize(title, 170) + ".mp3"
    }

    fun position(name: String): Int? = prefix.find(name)?.groupValues?.get(1)?.toInt()

    /** First free position after the numbered MP3 files already in a folder. */
    fun next(names: Collection<String>): Int =
        (names.filter { it.endsWith(".mp3", ignoreCase = true) }.mapNotNull(::position).maxOrNull() ?: 0) + 1
}
