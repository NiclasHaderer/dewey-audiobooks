package io.dewey.server.file.analyzer.impl

import io.dewey.server.common.extensions.countParents
import io.dewey.server.common.extensions.grandGrandParentName
import io.dewey.server.common.extensions.grandParentName
import io.dewey.server.common.extensions.parentName
import io.dewey.server.common.extensions.relativeToBase
import io.dewey.server.file.analyzer.AudioFileAnalysisResult
import io.dewey.server.file.analyzer.AudioFileAnalysisResultImpl
import io.dewey.server.file.analyzer.AudioFileAnalyzer
import io.dewey.server.file.tagger.ReadonlyFileTagger
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

class AudioFolderScanner : AudioFileAnalyzer {
    override val name = "AudioFolderScanner"
    private val bookPrefix = "^(?:(?:Book|Volume|Vol) ?)?(\\d\\d?) ?[.\\-: ]+ ?".toRegex()

    override fun analyze(
        filePath: Path,
        attrs: BasicFileAttributes,
        tags: ReadonlyFileTagger,
        libraryPath: Path,
    ): AudioFileAnalysisResult? {
        val cleanPath = filePath.relativeToBase(libraryPath) ?: return null
        val parentCount = cleanPath.countParents()
        if (parentCount != 2 && parentCount != 3) return null

        return this.getInformation(cleanPath, parentCount, tags)
    }

    private fun getInformation(
        path: Path,
        parentCount: Int,
        tags: ReadonlyFileTagger,
    ): AudioFileAnalysisResult {
        val folder = path.parentName()
        val prefix = bookPrefix.find(folder)
        val book = prefix?.let { folder.substring(it.range.last + 1) } ?: folder
        val author = if (parentCount == 2) path.grandParentName() else path.grandGrandParentName()
        val folderSeries = if (parentCount == 2) null else path.grandParentName()
        // The number in front of a book folder is its place in the series folder around it, not in a tagged one
        val (series, seriesIndex) =
            if (tags.series != null) {
                tags.series to tags.seriesIndex
            } else {
                folderSeries to (tags.seriesIndex ?: prefix?.takeIf { folderSeries != null }?.groupValues[1]?.toFloat())
            }
        return AudioFileAnalysisResultImpl(
            // Uses the filename as fallback
            title = tags.title,
            authors = tags.authors ?: listOf(author),
            book = tags.book ?: book,
            series = series,
            description = tags.description,
            date = tags.date,
            language = tags.language,
            trackNr = tags.trackNr,
            narrators = tags.narrators,
            seriesIndex = seriesIndex,
            asin = tags.asin,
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
