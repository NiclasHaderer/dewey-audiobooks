package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class FindFileTest {
    @TempDir
    lateinit var root: File

    private fun book(
        dir: String,
        vararg files: String,
        finished: Boolean = true,
    ) = File(root, dir).apply {
        mkdirs()
        files.forEach { File(this, it).writeText(it) }
        if (finished) File(this, BookFolders.RECORD).writeText("{}")
    }

    @Test
    fun `finds the file of a track among several books`() {
        book("one--a--1", "01-intro--track-1", "02-middle--track-2")
        val second = book("two--b--2", "01-intro--track-3")
        assertEquals(File(second, "01-intro--track-3"), BookFolders.findFile(root, "track-3"))
    }

    @Test
    fun `ignores a download that has not finished`() {
        val dir = book("one--a--1", "01-intro--track-1", finished = false)
        assertNull(BookFolders.findFile(root, "track-1"))
        File(dir, BookFolders.RECORD).writeText("{}")
        assertEquals(File(dir, "01-intro--track-1"), BookFolders.findFile(root, "track-1"))
    }

    @Test
    fun `finds nothing once the download is removed`() {
        val dir = book("one--a--1", "01-intro--track-1")
        dir.deleteRecursively()
        assertNull(BookFolders.findFile(root, "track-1"))
    }

    @Test
    fun `finds nothing before the first download`() {
        assertNull(BookFolders.findFile(File(root, "missing"), "track-1"))
    }

    @Test
    fun `only matches the whole id`() {
        book("one--a--1", "01-intro--track-11")
        assertNull(BookFolders.findFile(root, "1"))
        assertNull(BookFolders.findFile(root, "track-1"))
    }
}
