package io.dewey.server.file.analyzer

import io.dewey.server.file.analyzer.impl.FolderNames
import io.dewey.server.file.analyzer.impl.folderNames
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FolderNamesTest {
    private fun assertFolders(vararg expected: Pair<String, FolderNames>) =
        expected.forEach { (path, names) ->
            assertEquals(names, folderNames(Path.of(path)), path)
        }

    @Test
    fun `the last folders are the book, its series and its author`() =
        assertFolders(
            "Author/Book/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Series/Book/1.mp3" to FolderNames("Book", listOf("Author"), "Series"),
            "Fiction/English/Author/Series/Book/1.mp3" to FolderNames("Book", listOf("Author"), "Series"),
        )

    @Test
    fun `without an author folder there is nothing to read`() {
        assertNull(folderNames(Path.of("Book.m4b")))
        assertNull(folderNames(Path.of("Book/1.mp3")))
        assertNull(folderNames(Path.of("CD1/1.mp3")))
        assertNull(folderNames(Path.of("Book/CD1/1.mp3")))
    }

    @Test
    fun `a disc folder belongs to the book above it`() =
        assertFolders(
            "Author/Book/CD1/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Series/Book/Disc 02/1.mp3" to FolderNames("Book", listOf("Author"), "Series"),
            "Author/Book/disk 3/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Book/CD 1 of 2/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Book/part 1/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Series/Book/Part 1/CD 2/1.mp3" to FolderNames("Book", listOf("Author"), "Series"),
            "Author/Series/Part 1 - Dawn/1.mp3" to FolderNames("Part 1 - Dawn", listOf("Author"), "Series"),
            "Author/Book/Disc 1 - Dawn/1.mp3" to FolderNames("Book", listOf("Author")),
            "Author/Book/CD Extras/1.mp3" to FolderNames("CD Extras", listOf("Author"), "Book"),
        )
}
