package io.dewey.server.file.scanner

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class CoveringPathsTest {
    private fun batch(vararg paths: String) = LinkedHashSet<Path>().apply { paths.forEach { addCovering(Path.of(it)) } }

    private fun paths(vararg paths: String) = paths.map { Path.of(it) }.toSet()

    @Test
    fun `adding a parent drops the children already waiting`() {
        assertEquals(paths("/lib/Author"), batch("/lib/Author/Book/one.mp3", "/lib/Author/Book/two.mp3", "/lib/Author"))
    }

    @Test
    fun `a child under a waiting parent is covered by it`() {
        assertEquals(paths("/lib/Author"), batch("/lib/Author", "/lib/Author/Book/one.mp3"))
    }

    @Test
    fun `the widest path wins whatever order it arrives in`() {
        assertEquals(paths("/lib/A"), batch("/lib/A/Book/one.mp3", "/lib/A", "/lib/A/Book/two.mp3"))
    }

    @Test
    fun `adding the same path twice leaves one entry`() {
        assertEquals(paths("/lib/Author/Book"), batch("/lib/Author/Book", "/lib/Author/Book"))
    }

    @Test
    fun `siblings coexist`() {
        assertEquals(paths("/lib/A/one.mp3", "/lib/B/two.mp3"), batch("/lib/A/one.mp3", "/lib/B/two.mp3"))
    }

    @Test
    fun `a name that merely starts with another is not a child`() {
        assertEquals(paths("/lib/Dune 2/one.mp3", "/lib/Dune"), batch("/lib/Dune 2/one.mp3", "/lib/Dune"))
    }

    @Test
    fun `a deeper parent only drops its own subtree`() {
        assertEquals(
            paths("/lib/B/Book/two.mp3", "/lib/A"),
            batch("/lib/A/Book/one.mp3", "/lib/B/Book/two.mp3", "/lib/A"),
        )
    }
}
