package io.dewey.server.file.tagger

import io.dewey.server.common.imageContentType
import io.ktor.http.ContentType
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadonlyFileTaggerTest {
    private fun taglibFixture(name: String): Path =
        generateSequence(Path.of("").toAbsolutePath()) { it.parent }
            .map { it.resolve("taglib/src/test/resources/$name") }
            .first { it.exists() }

    @Test
    fun `reads the chapters and the exact length of an m4b`() {
        val tags = ReadonlyFileTagger(taglibFixture("chapters.m4b"))

        assertEquals(listOf("Chapter One", "Chapter Two", "Chapter Three"), tags.chapters.map { it.title })
        assertEquals(listOf(0L, 2000L, 4000L), tags.chapters.map { it.startMs })
        assertTrue(tags.durationMs > 4000, "the length must cover the last chapter, was ${tags.durationMs}ms")
    }

    @Test
    fun `a chapter whose title is only whitespace has no title`() {
        val tags = ReadonlyFileTagger(taglibFixture("blank-chapter.m4b"))

        assertEquals(listOf("Chapter One", null, "Chapter Three"), tags.chapters.map { it.title })
    }

    @Test
    fun `tags lose the spaces around them`() {
        val tags = ReadonlyFileTagger(taglibFixture("padded-tags.mp3"))

        assertEquals("Chapter One", tags.title)
        assertEquals("Kingdom of the Wicked", tags.book)
        assertEquals(listOf("Derek Landy"), tags.authors)
        assertEquals(listOf("Prologue"), tags.chapters.map { it.title })
    }

    @Test
    fun `takes the front cover a browser can show`() {
        // An unsupported tiff front cover, a png of something else and a jpeg front cover
        val cover = ReadonlyFileTagger(taglibFixture("pictures.mp3")).cover!!
        assertEquals(ContentType.Image.JPEG, imageContentType(cover))
    }

    @Test
    fun `reads the ASIN from an mp4 freeform tag`() {
        assertEquals("B017V4IM1G", ReadonlyFileTagger(taglibFixture("asin.m4b")).asin)
    }

    @Test
    fun `reads the ASIN from a lowercase audible_asin tag`() {
        assertEquals("B017V4IM1G", ReadonlyFileTagger(taglibFixture("audible-asin.mp3")).asin)
    }
}
