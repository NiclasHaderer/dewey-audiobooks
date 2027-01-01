package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.time.Instant

class UnsentPositionsTest {
    @TempDir
    lateinit var root: File

    private val positions get() = UnsentPositions(File(root, "positions"))

    private fun entry(positionMs: Long) =
        UnsentPositions.Entry("library", PlayStates.Progress(positionMs, Instant.fromEpochSeconds(0), emptyList()))

    @Test
    fun `keeps the newest position of each book until it is removed`() {
        positions.write("dune", entry(1_000))
        positions.write("dune", entry(2_000))
        positions.write("emma", entry(3_000))

        assertEquals(setOf("dune", "emma"), positions.bookIds().toSet())
        assertEquals("library", positions.read("dune")?.libraryId)
        assertEquals(2_000, positions.read("dune")?.progress?.positionMs)

        positions.remove("dune")

        assertEquals(listOf("emma"), positions.bookIds())
        assertNull(positions.read("dune"))
    }

    @Test
    fun `a write that was cut off is not a position`() {
        File(root, "positions").mkdirs()
        File(root, "positions/dune.json.partial").writeText("{")

        assertEquals(emptyList<String>(), positions.bookIds())
    }

    @Test
    fun `an unreadable position counts as none and can be replaced`() {
        positions.write("dune", entry(1_000))
        File(root, "positions/dune.json").writeText("{}")
        assertNull(positions.read("dune"))

        positions.write("dune", entry(2_000))
        assertEquals(entry(2_000), positions.read("dune"))
    }

    @Test
    fun `a book id cannot point outside the folder`() {
        assertThrows(IllegalArgumentException::class.java) { positions.write("../login", entry(1_000)) }
    }
}
