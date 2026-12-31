package io.dewey.server.file.analyzer.impl

import io.dewey.server.file.analyzer.AudioFileAnalyzer
import io.dewey.server.file.analyzer.FileMetadata
import io.dewey.server.file.tagger.ReadonlyFileTagger
import java.nio.file.Path

class TagScanner : AudioFileAnalyzer {
    override val name: String = "TagScanner"
    override val label = "Tag scanner"

    override fun analyze(
        filePath: Path,
        tags: ReadonlyFileTagger,
        libraryPath: Path,
    ) = FileMetadata(
        title = tags.title,
        authors = tags.authors.orEmpty(),
        book = tags.book,
        description = tags.description,
        date = tags.date,
        language = tags.language,
        trackNr = tags.trackNr,
        discNr = tags.discNr,
        narrators = tags.narrators,
        series = tags.series,
        seriesIndex = tags.seriesIndex,
        asin = tags.asin,
        isbn = tags.isbn,
        publisher = tags.publisher,
        genres = tags.genres,
        cover = tags.cover,
        chapters = tags.chapters,
    )
}
