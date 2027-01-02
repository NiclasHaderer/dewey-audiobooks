package io.dewey.server.file.analyzer.impl

import io.dewey.server.file.analyzer.AudioFileAnalysisResult
import io.dewey.server.file.analyzer.AudioFileAnalyzer
import io.dewey.server.file.analyzer.FileMetadata
import io.dewey.server.file.tagger.ReadonlyFileTagger
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import java.nio.file.Path
import kotlin.io.path.absolute

class AudioFileAnalyzerWrapper(
    private val analyzers: List<AudioFileAnalyzer>,
    private val combineFields: Boolean = false,
) {
    private val log = logger {}

    fun analyze(
        filePath: Path,
        libraryPath: Path,
    ): AudioFileAnalysisResult? {
        val tags = ReadonlyFileTagger(filePath)
        val results =
            analyzers.asSequence().mapNotNull { analyzer ->
                try {
                    analyzer.analyze(filePath, tags, libraryPath)
                } catch (e: Exception) {
                    log.error(e) { "Could not analyze file ${filePath.absolute()}" }
                    null
                }
            }
        val metadata =
            if (combineFields) {
                results.reduceOrNull(FileMetadata::fillFrom)?.takeIf { it.isComplete }
            } else {
                results.firstOrNull { it.isComplete }
            }
        if (metadata == null) return null

        return AudioFileAnalysisResult(
            metadata = metadata,
            durationMs = tags.durationMs,
            path = tags.path,
            lastModified = tags.lastModified,
            sizeBytes = tags.sizeBytes,
        )
    }
}
