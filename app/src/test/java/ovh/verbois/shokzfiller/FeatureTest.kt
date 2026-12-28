package ovh.verbois.shokzfiller

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ovh.verbois.shokzfiller.core.Audiobooks
import ovh.verbois.shokzfiller.core.BookOptions
import ovh.verbois.shokzfiller.core.Order
import ovh.verbois.shokzfiller.core.Track
import ovh.verbois.shokzfiller.data.ChartCache
import ovh.verbois.shokzfiller.device.SystemEntries
import ovh.verbois.shokzfiller.media.VoiceStore
import ovh.verbois.shokzfiller.ui.Sort
import ovh.verbois.shokzfiller.ui.sortedFor
import ovh.verbois.shokzfiller.update.GithubReleases
import ovh.verbois.shokzfiller.update.versionCode

class FeatureTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun numbersAfterWhatTheFolderHolds() {
        assertEquals("001 - Song.mp3", Order.name(1, 999, "Song"))
        assertEquals("03 - Song.mp3", Order.name(3, 4, "Song"))
        assertEquals(8, Order.next(listOf("001 - a.mp3", "007 - b.MP3", "12 - notes.txt", "c.mp3")))
        assertEquals(1, Order.next(emptyList()))
    }

    @Test
    fun rendersAnnouncementsLikeTheDesktop() {
        val options = BookOptions()
        assertEquals("Dune, de Herbert. Chapitre 1.", options.text(1, "Dune", "Herbert"))
        assertEquals("Chapitre 2.", options.text(2, "Dune", "Herbert"))
        assertEquals("", options.copy(announceChapters = false).text(2, "Dune", "Herbert"))
        assertEquals("Chapitre 1.", options.copy(announce = false).text(1, "Dune", ""))
        assertEquals("\$5 auteur inconnu x", options.copy(template = "\$\$5 \${author_name} \$chapter_title").text(1, "D", "", "x"))
        for (bad in listOf("", "\$unknown", "cost $")) {
            assertThrows(IllegalArgumentException::class.java) { BookOptions.validate(bad) }
        }
        assertThrows(IllegalArgumentException::class.java) { options.copy(rate = 130).validate() }
        assertThrows(IllegalArgumentException::class.java) { options.copy(voice = "x").validate() }
    }

    @Test
    fun hidesSystemEntries() {
        for (name in listOf("SYSTEM", "System Volume Information", "LOST.DIR", "FOUND.000", "._song.mp3", "\$RECYCLE.BIN")) {
            assertTrue(name, SystemEntries.isSystem(name))
        }
        assertTrue(!SystemEntries.isSystem("Music"))
    }

    @Test
    fun sortsAndFiltersTracks() {
        val tracks = listOf(Track("a", "Bravo", listOf("Zed"), duration = "4:00"), Track("b", "alpha", listOf("Yves"), duration = "1:00:00"))
        assertEquals(listOf("b", "a"), tracks.sortedFor(Sort.Title, "").map { it.videoId })
        assertEquals(listOf("a", "b"), tracks.sortedFor(Sort.Duration, "").map { it.videoId })
        assertEquals(listOf("b"), tracks.sortedFor(Sort.Original, "yv alp").map { it.videoId })
    }

    @Test
    fun keepsChartsForSixHours() {
        var now = 1_000L
        val file = File(temporary.root, "charts.json")
        ChartCache(file) { now }.put("BE", listOf(Track("a", "A", listOf("B"), "C", "1:00")))
        assertEquals("C", ChartCache(file) { now }.get("BE")!!.single().album)
        now += ChartCache.MAX_AGE
        assertNull(ChartCache(file) { now }.get("BE"))
    }

    @Test
    fun refusesVoiceArchivesThatLeaveTheirFolder() {
        fun archive(name: String): ByteArray {
            val bytes = ByteArrayOutputStream()
            TarArchiveOutputStream(BZip2CompressorOutputStream(bytes)).use { tar ->
                val entry = TarArchiveEntry(name).apply { size = 2 }
                tar.putArchiveEntry(entry)
                tar.write("hi".toByteArray())
                tar.closeArchiveEntry()
            }
            return bytes.toByteArray()
        }
        val into = temporary.newFolder("voice")
        VoiceStore.extract(ByteArrayInputStream(archive("model/tokens.txt")), into)
        assertEquals("hi", File(into, "model/tokens.txt").readText())
        assertThrows(IOException::class.java) {
            VoiceStore.extract(ByteArrayInputStream(archive("../escape")), into)
        }
        assertTrue(!File(temporary.root, "escape").exists())
    }

    private fun server(answers: Map<String, ByteArray>): (String) -> HttpURLConnection = { url ->
        val body = answers[url]
        object : HttpURLConnection(URL(url)) {
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun usingProxy() = false
            override fun getResponseCode() = if (body == null) 404 else 200
            override fun getInputStream() = ByteArrayInputStream(body)
            override fun getContentLengthLong() = body?.size?.toLong() ?: -1
        }
    }

    @Test
    fun installsOnlyNewerVerifiedReleases() {
        assertTrue(versionCode("2026.53.2")!! > versionCode("2026.53.1")!!)
        assertNull(versionCode("v1.0"))
        val base = "https://github.com/simon-verbois/shokz-filler-android/releases/download/2026.53.2/"
        val name = "Shokz-Filler-android-arm64-v8a.apk"
        val apk = "not really an apk".toByteArray()
        val sum = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
        val latest = """{"tag_name":"2026.53.2","body":"Notes","assets":[
            {"name":"$name","browser_download_url":"$base$name"},
            {"name":"$name.sha256","browser_download_url":"$base$name.sha256"}]}"""
        fun releases(checksum: String) =
            GithubReleases("arm64-v8a", server(mapOf(
                "https://api.github.com/repos/simon-verbois/shokz-filler-android/releases/latest" to latest.toByteArray(),
                base + name to apk, "$base$name.sha256" to "$checksum  $name\n".toByteArray())))
        val good = releases(sum)
        assertNull(good.check("2026.53.2"))
        val release = good.check("2026.53.1")!!
        assertTrue(release.installable)
        val folder = temporary.newFolder("updates")
        assertEquals("not really an apk", good.download(release, folder, {}).readText())
        folder.listFiles()!!.forEach { it.delete() }
        assertThrows(IOException::class.java) { releases("0".repeat(64)).download(release, folder, {}) }
        assertTrue(folder.listFiles()!!.isEmpty())
        // No published release yet.
        assertNull(GithubReleases("arm64-v8a", server(emptyMap())).check("0.1.0"))
    }

    @Test
    fun refusesDownloadsOutsideTheRepository() {
        val latest = """{"tag_name":"2027.1.1","assets":[
            {"name":"Shokz-Filler-android-x86_64.apk","browser_download_url":"https://example.org/a.apk"},
            {"name":"Shokz-Filler-android-x86_64.apk.sha256","browser_download_url":"https://example.org/a.sha256"}]}"""
        val release = GithubReleases("x86_64", server(mapOf(
            "https://api.github.com/repos/simon-verbois/shokz-filler-android/releases/latest" to latest.toByteArray())))
            .check("2026.53.1")!!
        assertTrue(!release.installable)
    }

    @Test
    fun plansOneFilePerChapterInOrder() {
        val json = org.json.JSONObject("""{"id":"i","media":{"metadata":{"title":"T","authorName":"A"},
            "audioFiles":[{"index":1,"ino":"9","duration":20,"metadata":{"filename":"a.m4b","relPath":"a.m4b"}}],
            "chapters":[{"title":"One","start":0},{"title":"Two","start":10}]}}""")
        val parts = Audiobooks.plan(Audiobooks.parse(json))
        assertEquals(listOf("01 - One.mp3", "02 - Two.mp3"), parts.map { it.filename })
    }
}
