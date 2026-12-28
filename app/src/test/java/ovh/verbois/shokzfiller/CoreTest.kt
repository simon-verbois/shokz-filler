package ovh.verbois.shokzfiller

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ovh.verbois.shokzfiller.core.Id3
import ovh.verbois.shokzfiller.core.Mp3
import ovh.verbois.shokzfiller.core.Naming
import ovh.verbois.shokzfiller.core.Tags
import ovh.verbois.shokzfiller.core.Track
import org.json.JSONObject
import ovh.verbois.shokzfiller.search.YouTubeMusic

/** [count] silent frames with the given header bytes, 626 bytes each. */
fun frames(count: Int, rate: Int = 0xB0, mode: Int = 0x00): ByteArray {
    val frame = ByteArray(626)
    byteArrayOf(0xFF.toByte(), 0xFB.toByte(), rate.toByte(), mode.toByte()).copyInto(frame)
    return ByteArray(626 * count).also { all -> repeat(count) { frame.copyInto(all, it * 626) } }
}

class CoreTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun namesLikeTheDesktopApplication() {
        assertEquals("ACDC - Back in Black.mp3", Naming.trackFilename("AC/DC", "Back in Black?"))
        assertEquals("Beyoncé - Déjà Vu.mp3", Naming.trackFilename("Beyonce\u0301", "Déjà   Vu"))
        assertEquals("_CON", Naming.sanitize("CON"))
        assertEquals("Untitled", Naming.sanitize("../.."))
        assertEquals(220, Naming.sanitize("é".repeat(400), 220).toByteArray().size)
    }

    @Test
    fun numbersTakenNamesIgnoringCase() {
        assertEquals("a.mp3", Naming.freeName("a.mp3", listOf("b.mp3")))
        assertEquals("a 3.mp3", Naming.freeName("a.mp3", listOf("A.MP3", "a 2.mp3")))
    }

    @Test
    fun replacesTheExistingTag() {
        val audio = frames(3)
        val source = temporary.newFile()
        source.writeBytes(Id3.tag(Tags("Old", "Old", "old")) + audio)
        val target = temporary.newFile()
        val tags = Tags("Déjà", "A, B", "abcdefghijk", "Album")
        Id3.write(source, target, tags)
        assertArrayEquals(Id3.tag(tags) + audio, target.readBytes())
        assertEquals("abcdefghijk", target.inputStream().use(Id3::sourceId))
        Mp3.validate(target)
    }

    @Test
    fun readsTheSourceIdentityWrittenByTheDesktop() {
        // ID3v2.4 with UTF-8 text is read as well.
        fun tag(description: String, version: Int): ByteArray {
            val body = byteArrayOf(3) + description.toByteArray() + byteArrayOf(0) + "vid".toByteArray()
            val frame = "TXXX".toByteArray() + byteArrayOf(0, 0, 0, body.size.toByte(), 0, 0) + body
            return "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0, 0, 0, 0, frame.size.toByte()) + frame
        }
        for (version in 3..4) {
            assertEquals("vid", Id3.sourceId(tag("SHOKZ_FILLER_SOURCE_ID", version).inputStream()))
        }
        assertEquals("", Id3.sourceId(tag("OTHER", 3).inputStream()))
        assertEquals("", Id3.sourceId(ByteArray(3).inputStream()))
    }

    @Test
    fun rejectsAnythingButTheTargetFormat() {
        fun file(bytes: ByteArray): File = temporary.newFile().apply { writeBytes(bytes) }
        Mp3.validate(file(frames(5)))
        for (bytes in listOf(frames(5, rate = 0x90), frames(5, rate = 0xB4), frames(5, mode = 0xC0),
            ByteArray(2000), ByteArray(0))) {
            assertThrows(IllegalArgumentException::class.java) { Mp3.validate(file(bytes)) }
        }
    }

    private fun parse(json: String) = YouTubeMusic.tracks(JSONObject(json))

    @Test
    fun parsesSongResults() {
        fun run(text: String, page: String? = null) =
            if (page == null) """{"text":"$text"}"""
            else """{"text":"$text","navigationEndpoint":{"browseEndpoint":{"browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"$page"}}}}}"""
        fun column(vararg runs: String) =
            """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[${runs.joinToString()}]}}}"""
        fun item(id: String, vararg columns: String) =
            """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"flexColumns":[${columns.joinToString()}]}}"""
        val linked =
            item("aaaaaaaaaaa", column(run("Song")), column(run("Band", "MUSIC_PAGE_TYPE_ARTIST"),
                run(" • "), run("Record", "MUSIC_PAGE_TYPE_ALBUM"), run(" • "), run("3:05")))
        val plain =
            item("bbbbbbbbbbb", column(run("Other")), column(run("One"), run(" & "), run("Two"),
                run(" • "), run("1:02:03")))
        val unlinked =
            item("ccccccccccc", column(run("Third")),
                column(run("Band"), run(" • "), run("Record"), run(" • "), run("4:00")))
        val third = parse("""{"contents":[$unlinked]}""").single()
        assertEquals(Track("ccccccccccc", "Third", listOf("Band"), "Record", "4:00"), third)
        val tracks = parse("""{"contents":[$linked,$plain,$linked,${item("bad", "")}]}""".replace(",\"flexColumns\":[]", ""))
        assertEquals(
            listOf(
                Track("aaaaaaaaaaa", "Song", listOf("Band"), "Record", "3:05"),
                Track("bbbbbbbbbbb", "Other", listOf("One", "Two"), "", "1:02:03"),
            ),
            tracks,
        )
    }
}
