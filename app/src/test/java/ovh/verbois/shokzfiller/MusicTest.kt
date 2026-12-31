package ovh.verbois.shokzfiller

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ovh.verbois.shokzfiller.search.Playlist
import ovh.verbois.shokzfiller.search.YouTubeMusic
import ovh.verbois.shokzfiller.search.authorization

private fun column(kind: String, vararg texts: String) =
    """{"musicResponsiveListItem${kind}ColumnRenderer":{"text":{"runs":[${texts.joinToString { """{"text":"$it"}""" }}]}}}"""

private fun item(id: String, title: String, artist: String, video: String) =
    """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"musicVideoType":"$video",
    "flexColumns":[${column("Flex", title)},${column("Flex", artist)}],"fixedColumns":[${column("Fixed", "3:00")}]}}"""

private fun shelf(items: String) = """{"musicPlaylistShelfRenderer":{"contents":[$items]}}"""

private fun card(id: String, title: String) =
    """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$title"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}"""

class MusicTest {
    @Test
    fun followsPagesAndIgnoresSuggestions() = runTest {
        val music = YouTubeMusic { _, body ->
            if (body.has("continuation")) {
                JSONObject("""{"a":{"appendContinuationItemsAction":{"continuationItems":[${item("bbbbbbbbbbb", "Two", "B", "MUSIC_VIDEO_TYPE_ATV")}]}}}""")
            } else {
                val more = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next"}}}}"""
                JSONObject("""{"a":${shelf(item("aaaaaaaaaaa", "One", "A", "MUSIC_VIDEO_TYPE_ATV") + "," + more)},
                    "suggestions":[${item("zzzzzzzzzzz", "No", "Z", "MUSIC_VIDEO_TYPE_ATV")}]}""")
            }
        }
        val tracks = music.playlist("PL1")
        assertEquals(listOf("One", "Two"), tracks.map { it.title })
        assertEquals("3:00", tracks[0].duration)
    }

    @Test
    fun aSongListedTwiceAppearsOnce() = runTest {
        val twice = item("aaaaaaaaaaa", "One", "A", "MUSIC_VIDEO_TYPE_ATV")
        val music = YouTubeMusic { _, _ -> JSONObject("""{"a":${shelf("$twice,$twice")}}""") }
        assertEquals(listOf("aaaaaaaaaaa"), music.playlist("PL1").map { it.videoId })
    }

    @Test
    fun replacesChartVideosWithTheirSongs() = runTest {
        val music = YouTubeMusic { endpoint, body ->
            when {
                endpoint == "search" ->
                    JSONObject("""{"c":[${item("sssssssssss", "Hit", "Star", "MUSIC_VIDEO_TYPE_ATV")}]}""")
                body.getString("browseId") == "FEmusic_charts" ->
                    JSONObject("""{"c":[${card("VLtrend", "Trending 20")},${card("VLtop", "Top 100 Music Videos")}]}""")
                else -> {
                    assertEquals("VLtop", body.getString("browseId"))
                    JSONObject("""{"c":${shelf(item("vvvvvvvvvvv", "Hit (Official Video)", "Star", "MUSIC_VIDEO_TYPE_OMV") +
                        "," + item("wwwwwwwwwww", "Unknown", "Nobody", "MUSIC_VIDEO_TYPE_UGC"))}}""")
                }
            }
        }
        assertEquals(listOf("sssssssssss"), music.top("BE").map { it.videoId })
    }

    @Test
    fun listsAccountPlaylists() = runTest {
        val music = YouTubeMusic { _, _ -> JSONObject("""{"c":[${card("FEnew", "New playlist")},${card("VLLM", "Liked")}]}""") }
        assertEquals(listOf(Playlist("LM", "Liked")), music.libraryPlaylists())
    }

    @Test
    fun signsOnlyWithASession() {
        assertNull(authorization("A=1", 0))
        assertEquals("SAPISIDHASH 1_", authorization("x=y; __Secure-3PAPISID=abc", 1)!!.take(14))
    }
}
