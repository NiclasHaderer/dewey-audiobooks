package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class UnsyncedPositionTest {
    @TempDir
    lateinit var root: File

    private fun book(id: String) =
        File(root, "book--$id").apply {
            mkdirs()
            BookFolders.writeRecord(this, """{"book":{"id":"$id","title":"Dune"},"files":{}}""")
        }

    @Test
    fun `finds the folder of a downloaded book`() {
        book("b1")
        val second = book("b2")
        File(root, "unfinished").mkdirs()

        assertEquals(second, BookFolders.findBook(root, "b2"))
        assertNull(BookFolders.findBook(root, "b3"))
    }

    @Test
    fun `stays when the page saves its record`() {
        val dir = book("b1")
        assertNull(BookFolders.readUnsyncedPosition(dir))

        BookFolders.writeUnsyncedPosition(dir, 83_000)
        BookFolders.writeRecord(dir, """{"book":{"id":"b1","title":"Dune Messiah"}}""")

        assertEquals(83_000, BookFolders.readUnsyncedPosition(dir))
    }

    @Test
    fun `is gone once the server has it`() {
        val dir = book("b1")
        BookFolders.writeUnsyncedPosition(dir, 83_000)

        BookFolders.clearUnsyncedPosition(dir)

        assertNull(BookFolders.readUnsyncedPosition(dir))
    }
}
