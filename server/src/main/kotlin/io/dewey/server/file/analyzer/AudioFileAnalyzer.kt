package io.dewey.server.file.analyzer

import io.dewey.server.file.analyzer.impl.AudioFileAnalyzerWrapper
import io.dewey.server.file.tagger.ReadonlyFileTagger
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import java.nio.file.Path

interface AudioFileAnalyzer {
    /** Libraries store it, so it has to stay the same */
    val name: String

    /** What users see */
    val label: String get() = name

    fun analyze(
        filePath: Path,
        tags: ReadonlyFileTagger,
        libraryPath: Path,
    ): FileMetadata?
}

class AudioFileAnalyzers(
    private val items: List<AudioFileAnalyzer>,
) : List<AudioFileAnalyzer> by items {
    private val log = logger {}

    private val byName by lazy { associateBy { it.name } }

    fun named(names: List<String>): List<AudioFileAnalyzer> = names.distinct().mapNotNull { byName[it] }

    fun forNames(
        names: List<String>,
        combineFields: Boolean = false,
    ): AudioFileAnalyzerWrapper {
        val libAnalyzer = named(names)

        if (libAnalyzer.isEmpty()) {
            log.error {
                "Library does not reference any available scanners" +
                    " (available scanners: ${map { it.name }})" +
                    " (library scanners: $names)"
            }
        }

        return AudioFileAnalyzerWrapper(libAnalyzer, combineFields)
    }
}
