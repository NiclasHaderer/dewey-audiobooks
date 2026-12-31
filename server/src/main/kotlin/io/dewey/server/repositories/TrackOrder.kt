package io.dewey.server.repositories

import io.dewey.server.common.extensions.naturalOrder
import io.dewey.server.database.tables.TrackRow
import io.dewey.server.database.tables.TrackTable
import io.dewey.server.database.tables.toTrackRow
import io.dewey.server.file.analyzer.impl.discNumber
import io.dewey.server.file.analyzer.impl.discNumberInFileName
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension
import kotlin.uuid.Uuid

/** The tracks of a book in the order they are played, each with the number it is shown with. */
context(_: Transaction)
internal fun orderedTracks(bookId: Uuid): List<Pair<TrackRow, Int>> {
    val tracks =
        TrackTable
            .selectAll()
            .where { TrackTable.book eq bookId }
            .map { it.toTrackRow() }
    // Its number could only say which track of the book it is
    if (tracks.size == 1) return listOf(tracks.single() to 1)
    val numbered = tracks.mapNotNull { row -> row.trackNr?.let { row to it } }
    // Incomplete numbering cannot be trusted
    val isNumbered = numbered.size == tracks.size
    if (isNumbered && numbered.distinctBy { (_, trackNr) -> trackNr }.size == tracks.size) {
        return numbered.sortedBy { (_, trackNr) -> trackNr }
    }

    val byPath = tracks.sortedWith(compareBy(naturalOrder) { it.path })
    // Only the names can tell whether a file next to the discs or parts is an intro or an epilogue
    val isMixed = tracks.distinctBy { (it.disc() == null) to Path.of(it.path).nameCount }.size > 1
    val ordered =
        if (isMixed) {
            byPath
        } else {
            // Every disc or part may start at track 1 again, but numbers that repeat within one say nothing about its order
            val isOrdered =
                isNumbered &&
                    tracks.distinctBy { Triple(it.partFolder(), it.disc(), it.trackNr) }.size == tracks.size
            byPath.sortedWith(
                compareBy<TrackRow, String>(naturalOrder) { it.partFolder() }
                    .thenBy { it.disc() }
                    .thenBy { row -> row.trackNr.takeIf { isOrdered } },
            )
        }
    return ordered.mapIndexed { index, row -> row to index + 1 }
}

// Someone named the folders and files, while rippers often tag every disc as the first of one
private fun TrackRow.disc(): Int? =
    Path.of(path).let { discNumber(it.parent.name) ?: discNumberInFileName(it.nameWithoutExtension) ?: discNr }

private fun TrackRow.partFolder(): String =
    Path
        .of(path)
        .parent
        .let { if (discNumber(it.name) != null) it.parent else it }
        .toString()
