package io.dewey.server.file.tagger

import io.dewey.server.common.imageContentType
import io.dewey.server.file.scanner.hostileFlac
import io.dewey.server.file.scanner.hostileMp3
import io.dewey.server.file.scanner.text
import io.dewey.server.file.scanner.userText
import io.ktor.http.ContentType
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadonlyFileTaggerTest {
    @TempDir
    lateinit var folder: Path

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

    private fun flac(vararg comments: String) =
        ReadonlyFileTagger(hostileFlac(folder.resolve("${comments.hashCode()}.flac"), comments.toList()))

    @Test
    fun `the series and its position can be in many tags`() =
        listOf(
            arrayOf("SERIES=Discworld", "SERIES-PART=3") to ("Discworld" to 3f),
            arrayOf("SERIES=Discworld", "PART=2.5", "CATALOGNUMBER=9") to ("Discworld" to 2.5f),
            arrayOf("SERIES=Discworld", "GROUPING=Fantasy", "WORK=Mort", "SERIES-PART=3") to ("Discworld" to 3f),
            arrayOf("MOVEMENTNAME=Discworld", "MOVEMENTNUMBER=4/41") to ("Discworld" to 4f),
            arrayOf("GROUPING=Discworld #3", "CATALOGNUMBER=1234") to ("Discworld" to 3f),
            arrayOf("WORK=Discworld, Book 3") to ("Discworld" to 3f),
            arrayOf("GROUPING=Discworld #3; Death #1") to ("Discworld" to 3f),
            arrayOf("GROUPING=Discworld", "CATALOGNUMBER=5") to ("Discworld" to 5f),
            arrayOf("GROUPING=Discworld - Book 3") to ("Discworld" to 3f),
            arrayOf("SERIES=Discworld #3", "MOVEMENTNAME=Death", "MOVEMENTNUMBER=1") to ("Discworld" to 3f),
            arrayOf("SERIES=Discworld", "MOVEMENTNAME=Death", "MOVEMENTNUMBER=1") to ("Discworld" to null),
            arrayOf("SERIES=Discworld; Death", "MOVEMENTNAME=discworld", "MOVEMENT=3") to ("Discworld" to 3f),
            arrayOf("SERIES=Discworld", "GROUPING=Discworld, Book 4", "CATALOGNUMBER=9") to ("Discworld" to 4f),
            arrayOf("SERIES=Discworld", "CATALOGNUMBER=9780552131063") to ("Discworld" to null),
            arrayOf("CATALOGNUMBER=1234") to (null to null),
            arrayOf("GROUPING=Fahrenheit 451") to ("Fahrenheit 451" to null),
            arrayOf("ALBUM=Mort") to (null to null),
        ).forEach { (comments, expected) ->
            val tags = flac(*comments)
            assertEquals(expected, tags.series to tags.seriesIndex, comments.joinToString())
        }

    @Test
    fun `several people in one tag are told apart`() {
        val tags = flac("ARTIST=Terry Pratchett, Neil Gaiman", "COMPOSER=Moss, Ada & Ben Holt")
        assertEquals(listOf("Terry Pratchett", "Neil Gaiman"), tags.authors)
        assertEquals(listOf("Ada Moss", "Ben Holt"), tags.narrators)
    }

    @Test
    fun `the album artist is the author when there is no artist`() {
        assertEquals(listOf("Terry Pratchett"), flac("ALBUMARTIST=Terry Pratchett").authors)
        assertEquals(listOf("Neil Gaiman"), flac("ALBUMARTIST=Terry Pratchett", "ARTIST=Neil Gaiman").authors)
    }

    @Test
    fun `reads the description, the publisher and the ISBN`() {
        val tags = flac("DESCRIPTION=About death", "COMMENT=Ripped", "PUBLISHER=Corgi", "ISBN=9780552131063")
        assertEquals("About death", tags.description)
        assertEquals("Corgi", tags.publisher)
        assertEquals("9780552131063", tags.isbn)
    }

    @Test
    fun `values that are too long are ignored`() {
        val tags =
            flac("PUBLISHER=${"a".repeat(256)}", "LABEL=Corgi", "ARTIST=${"de ".repeat(20_000)}", "ALBUMARTIST=Bo Li")
        assertEquals("Corgi", tags.publisher)
        assertEquals(listOf("Bo Li"), tags.authors)
    }

    @Test
    fun `reads the same from an mp3`() {
        val file =
            hostileMp3(
                folder.resolve("1.mp3"),
                text("MVNM", "Discworld"),
                text("MVIN", "4"),
                text("TPUB", "Corgi"),
                userText("ISBN", "9780552131063"),
            )
        val tags = ReadonlyFileTagger(file)
        assertEquals("Discworld" to 4f, tags.series to tags.seriesIndex)
        assertEquals("Corgi", tags.publisher)
        assertEquals("9780552131063", tags.isbn)

        val custom =
            hostileMp3(folder.resolve("2.mp3"), userText("series", "Discworld"), userText("series-part", "3"))
        assertEquals("Discworld" to 3f, ReadonlyFileTagger(custom).let { it.series to it.seriesIndex })
    }

    @Test
    fun `reads the same from an m4b`() {
        val custom = ReadonlyFileTagger(taglibFixture("custom-fields.m4b"))
        assertEquals("Discworld" to 4f, custom.series to custom.seriesIndex)
        assertEquals("Corgi" to "978", custom.publisher to custom.isbn)
        assertEquals(listOf("Ada Moss", "Ben Holt"), custom.narrators)

        val movement = ReadonlyFileTagger(taglibFixture("movement.m4b"))
        assertEquals("Discworld" to 5f, movement.series to movement.seriesIndex)
    }
}
