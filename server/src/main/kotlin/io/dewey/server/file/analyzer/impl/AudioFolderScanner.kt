package io.dewey.server.file.analyzer.impl

import io.dewey.server.common.extensions.relativeToBase
import io.dewey.server.file.analyzer.AudioFileAnalysisResult
import io.dewey.server.file.analyzer.AudioFileAnalysisResultImpl
import io.dewey.server.file.analyzer.AudioFileAnalyzer
import io.dewey.server.file.tagger.ReadonlyFileTagger
import kotlinx.datetime.LocalDate
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

class AudioFolderScanner : AudioFileAnalyzer {
    override val name = "AudioFolderScanner"

    override fun analyze(
        filePath: Path,
        attrs: BasicFileAttributes,
        tags: ReadonlyFileTagger,
        libraryPath: Path,
    ): AudioFileAnalysisResult? {
        val folders = filePath.relativeToBase(libraryPath)?.let(::folderNames) ?: return null
        // The number of a book folder is its place in the series folder around it, not in another one
        val isSameSeries = tags.series == null || tags.series.equals(folders.series, ignoreCase = true)
        return AudioFileAnalysisResultImpl(
            // Uses the filename as fallback
            title = tags.title,
            authors = tags.authors ?: folders.authors,
            book = tags.book ?: folders.book,
            series = tags.series ?: folders.series,
            description = tags.description,
            date = tags.date ?: folders.year?.let { LocalDate(it, 1, 1) },
            language = tags.language,
            trackNr = tags.trackNr,
            discNr = tags.discNr,
            narrators = tags.narrators.ifEmpty { folders.narrators },
            seriesIndex = tags.seriesIndex ?: folders.seriesIndex.takeIf { isSameSeries },
            asin = tags.asin ?: folders.asin,
            isbn = tags.isbn,
            publisher = tags.publisher,
            genres = tags.genres,
            cover = tags.cover,
            chapters = tags.chapters,
            durationMs = tags.durationMs,
            path = tags.path,
            lastModified = tags.lastModified,
            sizeBytes = tags.sizeBytes,
        )
    }
}
