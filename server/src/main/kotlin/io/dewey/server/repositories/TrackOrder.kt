package io.dewey.server.repositories

import io.dewey.server.common.extensions.naturalOrder
import io.dewey.server.database.tables.TrackRow
import io.dewey.server.database.tables.TrackTable
import io.dewey.server.database.tables.toTrackRow
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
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
    val byNumber = compareBy<TrackRow> { it.trackNr }
    val byDisc = compareBy<TrackRow> { it.discNr }.then(byNumber)
    val hasNumbers = tracks.all { it.trackNr != null }
    // Numbers that are missing or repeat cannot be trusted, unless every disc starts at track 1 again
    return when {
        hasNumbers && tracks.distinctBy { it.trackNr }.size == tracks.size -> {
            tracks.sortedWith(byNumber).map { it to it.trackNr!! }
        }

        hasNumbers && tracks.all { it.discNr != null } &&
            tracks.distinctBy { it.discNr to it.trackNr }.size == tracks.size -> {
            tracks.sortedWith(byDisc).mapIndexed { index, row -> row to index + 1 }
        }

        else -> {
            tracks.sortedWith(compareBy(naturalOrder) { it.path }).mapIndexed { index, row -> row to index + 1 }
        }
    }
}
