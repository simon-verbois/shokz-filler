package ovh.verbois.shokzfiller.core

import java.io.File
import java.io.RandomAccessFile

/** Checks the required target: MPEG-1 Layer III, CBR 192 kbps, 44.1 kHz, stereo or mono. */
object Mp3 {
    fun validate(file: File, channels: Int = 2, maxFrames: Int = 200) {
        RandomAccessFile(file, "r").use { input ->
            val header = ByteArray(10)
            var position = 0L
            if (input.length() >= 10) {
                input.readFully(header)
                position = Id3.tagLength(header).toLong()
            }
            var frames = 0
            val frame = ByteArray(4)
            while (frames < maxFrames && position + 4 <= input.length()) {
                input.seek(position)
                input.readFully(frame)
                val b = frame.map { it.toInt() and 0xff }
                if (frames > 0 && String(frame, 0, 3, Charsets.US_ASCII) == "TAG") break
                require(b[0] == 0xff && b[1] and 0xfe == 0xfa) { "Not an MPEG-1 Layer III stream" }
                require(b[2] shr 4 == 11) { "Bitrate is not 192 kbps" }
                require(b[2] shr 2 and 3 == 0) { "Sample rate is not 44.1 kHz" }
                require((b[3] shr 6 == 3) == (channels == 1)) { "Audio is not ${if (channels == 1) "mono" else "stereo"}" }
                position += 144 * 192_000 / 44_100 + (b[2] shr 1 and 1)
                frames++
            }
            require(frames >= 2) { "The MP3 has no audio" }
        }
    }
}
