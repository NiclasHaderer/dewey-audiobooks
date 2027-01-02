package io.dewey.server.file.analyzer

import io.dewey.metadata.responses.MetadataLanguage
import io.dewey.server.database.tables.TrackChapter
import kotlinx.datetime.LocalDate

/** What one analyzer knows about a file. Anything it does not know is empty, so that another one can fill it. */
class FileMetadata(
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val book: String? = null,
    val description: String? = null,
    val date: LocalDate? = null,
    val language: MetadataLanguage? = null,
    val trackNr: Int? = null,
    val discNr: Int? = null,
    val narrators: List<String> = emptyList(),
    val series: String? = null,
    val seriesIndex: Float? = null,
    val asin: String? = null,
    val isbn: String? = null,
    val publisher: String? = null,
    val genres: List<String> = emptyList(),
    val cover: ByteArray? = null,
    val chapters: List<TrackChapter> = emptyList(),
) {
    /** A file without an author or a book has no place in the library. */
    val isComplete get() = authors.isNotEmpty() && book != null

    fun fillFrom(other: FileMetadata): FileMetadata {
        // A series with an index says more than one without, and the index only means something in its own series
        val isOtherSeriesMoreComplete = seriesIndex == null && other.seriesIndex != null && other.series != null
        // A folder only names the year, which is stored as its first day
        val isOnlyYear = date != null && date == other.date?.let { LocalDate(it.year, 1, 1) }
        return FileMetadata(
            title = title ?: other.title,
            authors = authors.ifEmpty { other.authors },
            book = book ?: other.book,
            description = description ?: other.description,
            date = if (isOnlyYear) other.date else date ?: other.date,
            language = language ?: other.language,
            trackNr = trackNr ?: other.trackNr,
            discNr = discNr ?: other.discNr,
            narrators = narrators.ifEmpty { other.narrators },
            series = if (isOtherSeriesMoreComplete) other.series else series ?: other.series,
            seriesIndex = seriesIndex ?: other.seriesIndex,
            asin = asin ?: other.asin,
            isbn = isbn ?: other.isbn,
            publisher = publisher ?: other.publisher,
            genres = genres.ifEmpty { other.genres },
            cover = cover ?: other.cover,
            chapters = chapters.ifEmpty { other.chapters },
        )
    }
}
