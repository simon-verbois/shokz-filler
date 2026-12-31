package ovh.verbois.shokzfiller

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ovh.verbois.shokzfiller.media.isWholeZip

class YtDlpFileTest {
    @get:Rule val folder = TemporaryFolder()

    private fun script(): File {
        val file = folder.newFile()
        file.outputStream().use { output ->
            output.write("#!/usr/bin/env python3\n".toByteArray())
            ZipOutputStream(output).use {
                it.putNextEntry(ZipEntry("__main__.py"))
                it.write("print()".repeat(100).toByteArray())
            }
        }
        return file
    }

    @Test
    fun aCompleteScriptIsKept() = assertTrue(isWholeZip(script()))

    @Test
    fun anEmptyCutOrMissingScriptIsNot() {
        val whole = script().readBytes()
        assertFalse(isWholeZip(folder.newFile()))
        assertFalse(isWholeZip(folder.newFile().apply { writeBytes(whole.copyOf(whole.size - 10)) }))
        assertFalse(isWholeZip(folder.newFile().apply { writeBytes(ByteArray(whole.size)) }))
        assertFalse(isWholeZip(File(folder.root, "missing")))
    }
}
