package io.dewey.server.file.analyzer

import io.dewey.server.file.analyzer.impl.AudioFolderScanner
import io.dewey.server.file.scanner.hostileFlac
import io.dewey.server.file.tagger.ReadonlyFileTagger
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.readAttributes
import kotlin.test.Test
import kotlin.test.assertEquals

class AudioFolderScannerTest {
    @TempDir
    lateinit var folder: Path

    private fun seriesOf(vararg tags: String): Pair<String?, Float?> {
        val root = folder.toRealPath()
        val file = hostileFlac(root.resolve("Terry Pratchett/Discworld/4 - Mort/1.flac"), tags.toList())
        val result = AudioFolderScanner()
            .analyze(file, file.readAttributes<BasicFileAttributes>(), ReadonlyFileTagger(file), root)!!
        return result.series to result.seriesIndex
    }

    @Test
    fun `the position of the folder counts unless the tags name another one or another series`() {
        assertEquals("Discworld" to 4f, seriesOf())
        assertEquals("Discworld" to 4f, seriesOf("SERIES=Discworld"))
        assertEquals("Discworld" to 4f, seriesOf("CATALOGNUMBER=1234"))
        assertEquals("Discworld" to 5f, seriesOf("SERIES=Discworld", "SERIES-PART=5"))
        assertEquals("Death" to null, seriesOf("SERIES=Death"))
    }
}
