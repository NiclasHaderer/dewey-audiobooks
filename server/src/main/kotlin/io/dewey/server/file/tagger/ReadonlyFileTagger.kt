package io.dewey.server.file.tagger

import io.dewey.metadata.responses.MetadataLanguage
import io.dewey.server.common.MAX_IMAGE_BYTES
import io.dewey.server.common.extensions.canonicalString
import io.dewey.server.common.extensions.lastModifiedInstant
import io.dewey.server.common.imageContentType
import io.dewey.server.database.tables.TrackChapter
import io.dewey.server.file.analyzer.impl.parseNames
import io.dewey.server.file.analyzer.impl.splitSeriesIndex
import io.dewey.taglib.TagLibFile
import kotlinx.datetime.LocalDate
import java.nio.file.Path
import kotlin.io.path.fileSize
import kotlin.io.path.nameWithoutExtension
import kotlin.time.Instant

class ReadonlyFileTagger(
    filePath: Path,
) {
    constructor(path: String) : this(Path.of(path))

    private val properties: Map<String, List<String>>

    val cover: ByteArray?
    val chapters: List<TrackChapter>
    val durationMs: Long
    val path: String = filePath.canonicalString()
    val lastModified: Instant = filePath.lastModifiedInstant()
    val sizeBytes: Long = filePath.fileSize()

    init {
        TagLibFile(filePath).use { file ->
            properties = file.properties()
            val pictures =
                file.pictures().filter { it.data.size <= MAX_IMAGE_BYTES && imageContentType(it.data) != null }
            cover = (pictures.find { it.type == "Front Cover" } ?: pictures.firstOrNull())?.data
            chapters = file.chapters().map { TrackChapter(it.title?.trim()?.ifEmpty { null }, it.startMs) }
            durationMs = file.lengthInMilliseconds.toLong()
        }
    }

    val title: String
        get() = first("TITLE") ?: Path.of(path).nameWithoutExtension

    val description: String?
        get() = first("PODCASTDESC") ?: first("DESCRIPTION") ?: first("COMMENT")

    val date: LocalDate?
        get() = parseDate(first("ORIGINALDATE") ?: first("RELEASEDATE") ?: first("DATE"))

    /** TagLib splits multi-valued fields for us, replacing the NUL separated string jaudiotagger produced. */
    val authors: List<String>?
        get() = names("ARTIST").ifEmpty { names("ALBUMARTIST") }.ifEmpty { null }

    val book: String?
        get() = first("ALBUM")

    val genres: List<String>
        get() = properties["GENRE"].orEmpty().cleaned()

    val language: MetadataLanguage?
        get() = MetadataLanguage.fromTag(first("LANGUAGE"))

    val trackNr: Int?
        get() = numberOf("TRACKNUMBER")

    val discNr: Int?
        get() = numberOf("DISCNUMBER")

    val narrators: List<String>
        get() = names("COMPOSER")

    val publisher: String?
        get() = short("PUBLISHER") ?: short("LABEL")

    val isbn: String?
        get() = short("ISBN")

    val series: String?
        get() = numberedSeries.first

    val seriesIndex: Float?
        get() = numberedSeries.second

    private val numberedSeries: Pair<String?, Float?> by lazy {
        val movement =
            numbered("MOVEMENTNAME")?.let { (name, number) ->
                name to (number ?: index("MOVEMENTNUMBER") ?: index("MOVEMENT"))
            }
        val candidates = listOfNotNull(numbered("SERIES"), movement, numbered("WORK"), numbered("GROUPING"))
        val name = candidates.firstOrNull()?.first
        val number =
            index("SERIES-PART") ?: index("PART")
                ?: candidates.filter { it.first.equals(name, ignoreCase = true) }.firstNotNullOfOrNull { it.second }
                // Publishers also put their own numbers there
                ?: index("CATALOGNUMBER")
        name to number
    }

    /** Only the first of several series, like in "Discworld #3; Death #1". */
    private fun numbered(key: String): Pair<String, Float?>? =
        short(key)
            ?.substringBefore(';')
            ?.trim()
            ?.ifEmpty { null }
            ?.let(::splitSeriesIndex)

    val asin: String?
        get() = short("ASIN") ?: short("AUDIBLE_ASIN")

    /** Both "3" and "3/12" are the third one. */
    private fun numberOf(key: String): Int? = first(key)?.substringBefore('/')?.trim()?.toIntOrNull()

    private fun index(key: String): Float? =
        first(key)
            ?.split(';', '/')
            ?.first()
            ?.trim()
            ?.toFloatOrNull()
            ?.takeIf { it in 0f..<1000f }

    private fun names(key: String): List<String> =
        properties[key]
            .orEmpty()
            .filter { it.length <= MAX_NAMES_LENGTH }
            .flatMap(::parseNames)
            .cleaned()

    private fun first(key: String): String? = properties[key]?.firstOrNull()?.trim()?.ifEmpty { null }

    /** The columns of the publisher, the ISBN and the ASIN take no more. */
    private fun short(key: String): String? = first(key)?.takeIf { it.length <= 255 }

    private companion object {
        /** Every author is looked up and created while the import holds the only write lock of the database. */
        const val MAX_NAMES = 100

        /** Matching a surname in a longer text can overflow the stack. */
        const val MAX_NAMES_LENGTH = 5_000

        fun List<String>.cleaned(): List<String> = mapNotNull { it.trim().ifBlank { null } }.distinct().take(MAX_NAMES)

        /** Tags carry either a full date or a bare year, depending on the format and tagger. */
        fun parseDate(value: String?): LocalDate? {
            val date = value?.trim()?.ifEmpty { null } ?: return null
            runCatching { return LocalDate.parse(date.take(10)) }
            return date.take(4).toIntOrNull()?.let { LocalDate(it, 1, 1) }
        }
    }
}
