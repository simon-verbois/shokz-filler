package ovh.verbois.shokzfiller

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import ovh.verbois.shokzfiller.books.BookFolders
import ovh.verbois.shokzfiller.core.Audiobook

class BookFoldersTest {
    private val series = "The Very Long Chronicles of a Series Whose Name Never Seems to Come to an End"

    @Test
    fun queuedBooksWithTheSameShortenedNameDoNotShareAFolder() {
        val root = FakeFolder()
        val folders = BookFolders()
        val first = Audiobook("1", "$series, Volume 1", "Author")
        val second = Audiobook("2", "$series, Volume 2", "Author")
        assertEquals(first.folderName, second.folderName)

        // Nothing is on the headset yet: the copies are still queued.
        assertNotEquals(folders.choose(root, first), folders.choose(root, second))
    }

    @Test
    fun namesThatOnlyDifferByCaseAreOneFolderOnTheHeadset() {
        val folders = BookFolders()
        val first = folders.choose(FakeFolder(), Audiobook("1", "Dune", "Herbert"))
        val second = folders.choose(FakeFolder(), Audiobook("2", "DUNE", "herbert"))
        assertNotEquals(first.lowercase(), second.lowercase())
    }

    @Test
    fun theSameBookSentAgainKeepsItsFolder() {
        val folders = BookFolders()
        val book = Audiobook("1", "Dune", "Herbert")
        assertEquals(folders.choose(FakeFolder(), book), folders.choose(FakeFolder(), book))
    }
}
