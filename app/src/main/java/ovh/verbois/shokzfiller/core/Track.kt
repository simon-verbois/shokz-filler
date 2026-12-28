package ovh.verbois.shokzfiller.core

data class Track(
    val videoId: String,
    val title: String,
    val artists: List<String>,
    val album: String = "",
    val duration: String = "",
) {
    val artist: String get() = artists.joinToString(", ").ifEmpty { "Unknown artist" }

    /** Seconds of a "4:26" or "1:02:03" duration, 0 when unknown. */
    val seconds: Int
        get() = duration.split(':').fold(0) { total, part -> total * 60 + (part.toIntOrNull() ?: return 0) }
}
