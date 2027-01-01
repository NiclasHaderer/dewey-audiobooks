package io.dewey.server.repositories

import io.dewey.models.Book
import io.dewey.models.ListenedBook
import io.dewey.models.ListeningDay
import io.dewey.models.ListeningHistoryEntry
import io.dewey.models.ListeningSession
import io.dewey.models.PlayStatus
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.config.DeweyConfig
import io.dewey.server.database.rows.booksToModels
import io.dewey.server.database.rows.toBookRow
import io.dewey.server.database.tables.BookTable
import io.dewey.server.database.tables.ListeningSessionTable
import io.dewey.server.database.tables.SeriesBookTable
import io.dewey.server.database.tables.TrackTable
import io.dewey.server.database.tables.UserBookProgressRow
import io.dewey.server.database.tables.UserBookProgressTable
import io.dewey.server.database.tables.insert
import io.dewey.server.database.tables.toListeningSession
import io.dewey.server.database.tables.toUserBookProgressRow
import io.dewey.server.database.tables.update
import io.dewey.server.plugins.auth.DeweyPrincipalImpl
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.compoundAnd
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.sum
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.upsert
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Once the position is this close to the end, the book counts as listened. */
private const val FINISHED_THRESHOLD_MS = 30_000L

private val WEEK: Duration = 7.days

/** Series whose last finished book lies further back than this many finished books are not followed up. */
private const val FINISHED_SERIES_LOOKBACK = 200

private data class SeriesLink(
    val series: Uuid,
    val book: Uuid,
    val index: Float,
)

interface ProgressRepository {
    fun upsert(
        userId: Uuid,
        libraryId: Uuid,
        bookId: Uuid,
        positionMs: Long,
        at: Instant,
        sessions: List<ListeningSession>,
    )

    fun setFinished(
        userId: Uuid,
        libraryId: Uuid,
        bookId: Uuid,
        finished: Boolean,
    )

    fun setDismissed(
        userId: Uuid,
        libraryId: Uuid,
        bookId: Uuid,
        dismissed: Boolean,
    )

    fun continueListening(
        principal: DeweyPrincipalImpl,
        limit: Int,
    ): List<Book>

    /** For each series the user finished a book of, the book after it, if they have not touched that one yet. */
    fun nextInSeries(
        principal: DeweyPrincipalImpl,
        limit: Int,
    ): List<Book>

    fun history(
        principal: DeweyPrincipalImpl,
        limit: Int,
        offset: Long,
        from: Instant? = null,
        to: Instant? = null,
    ): List<ListeningHistoryEntry>

    fun historyTotal(
        principal: DeweyPrincipalImpl,
        from: Instant? = null,
        to: Instant? = null,
    ): Long

    /** How long the user listened on each day, without the days they did not. */
    fun listeningDays(
        principal: DeweyPrincipalImpl,
        timeZone: TimeZone,
    ): List<ListeningDay>

    /** The books the user listened to the longest come first. */
    fun listenedBooks(
        principal: DeweyPrincipalImpl,
        limit: Int,
        from: Instant?,
        to: Instant?,
    ): List<ListenedBook>
}

class ProgressRepositoryImpl :
    ProgressRepository,
    KoinComponent {
    private val config by inject<DeweyConfig>()

    override fun upsert(
        userId: Uuid,
        libraryId: Uuid,
        bookId: Uuid,
        positionMs: Long,
        at: Instant,
        sessions: List<ListeningSession>,
    ) {
        transaction {
            if (positionMs < 0) throw ErrorResponse.userError("positionMs must not be negative")
            val durationMs = durationOfBookIn(libraryId, bookId)
            sessions.forEach { save(it, userId, libraryId, bookId) }

            val reachedAt = minOf(at, Clock.System.now())
            val existing = row(userId, bookId)
            // A device that was offline can send an old position after another device has already saved a newer one
            if (existing != null && existing.updatedAt > reachedAt) return@transaction
            val finished = durationMs > 0 && positionMs >= durationMs - FINISHED_THRESHOLD_MS

            val updated =
                UserBookProgressRow(
                    user = userId,
                    book = bookId,
                    library = libraryId,
                    positionMs = positionMs,
                    updatedAt = reachedAt,
                    // Seeking back out of the finished window means the book is being re-listened to
                    finishedAt = if (finished) existing?.finishedAt ?: reachedAt else null,
                    // Playing a dismissed book undoes the dismissal - it belongs back in continue listening
                    dismissedAt = null,
                )
            write(existing, updated)
        }
    }

    override fun setFinished(
        userId: Uuid,
        libraryId: Uuid,
        bookId: Uuid,
        finished: Boolean,
    ) {
        transaction {
            durationOfBookIn(libraryId, bookId)
            val now = Clock.System.now()
            val existing = row(userId, bookId)
            val updated =
                UserBookProgressRow(
                    user = userId,
                    book = bookId,
                    library = libraryId,
                    // Marking a book is an annotation, not a seek. Overwriting the position here would
                    // throw away the listener's place, and un-marking could never give it back.
                    positionMs = existing?.positionMs ?: 0,
                    updatedAt = now,
                    finishedAt = if (finished) now else null,
                    // Un-finishing says "I want to keep going", so it belongs back in continue listening
                    dismissedAt = if (finished) existing?.dismissedAt else null,
                )
            write(existing, updated)
        }
    }

    override fun setDismissed(
        userId: Uuid,
        libraryId: Uuid,
        bookId: Uuid,
        dismissed: Boolean,
    ) {
        transaction {
            durationOfBookIn(libraryId, bookId)
            val now = Clock.System.now()
            val existing = row(userId, bookId) ?: throw ErrorResponse.notFound("Progress", bookId)
            val updated = existing.copy(updatedAt = now, dismissedAt = if (dismissed) now else null)
            write(existing, updated)
        }
    }

    override fun continueListening(
        principal: DeweyPrincipalImpl,
        limit: Int,
    ): List<Book> =
        transaction {
            val userId = principal.userId
            val readable = principal.readableLibraries
            val cutoff = Clock.System.now() - WEEK * config.continueListeningWeeks
            val rows =
                (UserBookProgressTable innerJoin BookTable)
                    .select(UserBookProgressTable.columns)
                    .where {
                        (UserBookProgressTable.user eq userId) and
                            (UserBookProgressTable.library inList readable) and
                            BookTable.visible and
                            UserBookProgressTable.finishedAt.isNull() and
                            UserBookProgressTable.dismissedAt.isNull() and
                            (UserBookProgressTable.positionMs greater 0L) and
                            (UserBookProgressTable.updatedAt greaterEq cutoff)
                    }.orderBy(UserBookProgressTable.updatedAt to SortOrder.DESC)
                    .limit(limit)
                    .map { it.toUserBookProgressRow() }

            val books = booksById(rows.map { it.book }, userId, readable)
            rows.mapNotNull { books[it.book] }
        }

    override fun nextInSeries(
        principal: DeweyPrincipalImpl,
        limit: Int,
    ): List<Book> =
        transaction {
            val userId = principal.userId
            val readable = principal.readableLibraries
            val progress =
                UserBookProgressTable
                    .selectAll()
                    .where {
                        (UserBookProgressTable.user eq userId) and (UserBookProgressTable.library inList readable)
                    }.map { it.toUserBookProgressRow() }
            val touched =
                progress.filter { it.status != PlayStatus.UNPLAYED || it.dismissedAt != null }.map { it.book }.toSet()
            val finished =
                progress
                    .filter { it.finishedAt != null }
                    .sortedByDescending { it.finishedAt }
                    .take(FINISHED_SERIES_LOOKBACK)
            if (finished.isEmpty()) return@transaction emptyList()

            val finishedIds = finished.map { it.book }
            val seriesIds =
                SeriesBookTable
                    .select(SeriesBookTable.series)
                    .where { SeriesBookTable.book inList finishedIds }
                    .map { it[SeriesBookTable.series].value }
                    .distinct()
            // Books without a number in the series have no place in its order, so they are never "next"
            val links =
                (SeriesBookTable innerJoin BookTable)
                    .select(SeriesBookTable.series, SeriesBookTable.book, SeriesBookTable.seriesIndex)
                    .where { (SeriesBookTable.series inList seriesIds) and BookTable.visible }
                    .mapNotNull { row ->
                        val index = row[SeriesBookTable.seriesIndex] ?: return@mapNotNull null
                        SeriesLink(row[SeriesBookTable.series].value, row[SeriesBookTable.book].value, index)
                    }
            val linksBySeries = links.groupBy { it.series }.mapValues { (_, entries) -> entries.sortedBy { it.index } }
            val seriesOfBook = links.groupBy({ it.book }, { it.series })

            val finishedSet = finishedIds.toSet()
            // Walking the finished books newest first puts the series listened to most recently in front
            val next =
                finished
                    .asSequence()
                    .flatMap { seriesOfBook[it.book].orEmpty() }
                    .distinct()
                    .mapNotNull { series ->
                        val entries = linksBySeries.getValue(series)
                        val lastFinished = entries.filter { it.book in finishedSet }.maxOf { it.index }
                        entries.firstOrNull { it.index > lastFinished }?.book?.takeUnless { it in touched }
                    }.distinct()
                    .take(limit)
                    .toList()

            val books = booksById(next, userId, readable)
            next.mapNotNull { books[it] }
        }

    override fun history(
        principal: DeweyPrincipalImpl,
        limit: Int,
        offset: Long,
        from: Instant?,
        to: Instant?,
    ): List<ListeningHistoryEntry> =
        transaction {
            val rows =
                ListeningSessionTable
                    .selectAll()
                    .where { startedBetween(principal, from, to) }
                    .orderBy(ListeningSessionTable.startedAt to SortOrder.DESC)
                    .offset(offset)
                    .limit(limit)
                    .toList()

            val books = booksById(
                rows.mapNotNull { it[ListeningSessionTable.book]?.value },
                principal.userId,
                principal.readableLibraries,
            )
            rows.map { row ->
                ListeningHistoryEntry(books[row[ListeningSessionTable.book]?.value], row.toListeningSession())
            }
        }

    override fun historyTotal(
        principal: DeweyPrincipalImpl,
        from: Instant?,
        to: Instant?,
    ): Long = transaction { ListeningSessionTable.selectAll().where { startedBetween(principal, from, to) }.count() }

    override fun listeningDays(
        principal: DeweyPrincipalImpl,
        timeZone: TimeZone,
    ): List<ListeningDay> =
        transaction {
            ListeningSessionTable
                .select(ListeningSessionTable.startedAt, ListeningSessionTable.listenedMs)
                .where { startedBetween(principal, from = null, to = null) }
                .groupingBy { it[ListeningSessionTable.startedAt].toLocalDateTime(timeZone).date }
                .fold(0L) { listenedMs, session -> listenedMs + session[ListeningSessionTable.listenedMs] }
                .map { (date, listenedMs) -> ListeningDay(date, listenedMs) }
                .sortedBy { it.date }
        }

    override fun listenedBooks(
        principal: DeweyPrincipalImpl,
        limit: Int,
        from: Instant?,
        to: Instant?,
    ): List<ListenedBook> =
        transaction {
            val listenedMs = ListeningSessionTable.listenedMs.sum()
            val ranking =
                (ListeningSessionTable innerJoin BookTable)
                    .select(BookTable.id, listenedMs)
                    .where { startedBetween(principal, from, to) and BookTable.visible }
                    .groupBy(BookTable.id)
                    .orderBy(listenedMs to SortOrder.DESC)
                    .limit(limit)
                    .map { it[BookTable.id].value to (it[listenedMs] ?: 0) }

            val books = booksById(ranking.map { it.first }, principal.userId, principal.readableLibraries)
            ranking.mapNotNull { (id, listened) -> books[id]?.let { ListenedBook(it, listened) } }
        }

    private fun startedBetween(
        principal: DeweyPrincipalImpl,
        from: Instant?,
        to: Instant?,
    ): Op<Boolean> =
        listOfNotNull(
            ListeningSessionTable.user eq principal.userId,
            // Null once the library is deleted, which leaves nothing in the session that needs protecting
            ListeningSessionTable.library.isNull() or
                (ListeningSessionTable.library inList principal.readableLibraries),
            from?.let { ListeningSessionTable.startedAt greaterEq it },
            to?.let { ListeningSessionTable.startedAt less it },
        ).compoundAnd()

    context(_: Transaction)
    private fun save(
        session: ListeningSession,
        userId: Uuid,
        libraryId: Uuid,
        bookId: Uuid,
    ) {
        ListeningSessionTable.upsert(where = { ListeningSessionTable.user eq userId }) {
            it[id] = session.id
            it[user] = userId
            it[book] = bookId
            it[library] = libraryId
            it[startedAt] = session.startedAt
            it[endedAt] = session.endedAt
            it[startPositionMs] = session.startPositionMs
            it[endPositionMs] = session.endPositionMs
            it[listenedMs] = session.listenedMs
        }
    }

    context(_: Transaction)
    private fun write(
        existing: UserBookProgressRow?,
        updated: UserBookProgressRow,
    ) {
        if (existing == null) UserBookProgressTable.insert(updated) else UserBookProgressTable.update(updated)
    }

    context(_: Transaction)
    private fun booksById(
        bookIds: List<Uuid>,
        userId: Uuid,
        readable: Collection<Uuid>,
    ): Map<Uuid, Book> {
        // A page of history is mostly the same few books repeated
        val ids = bookIds.distinct()
        if (ids.isEmpty()) return emptyMap()
        val rows =
            BookTable
                .selectAll()
                .where { (BookTable.id inList ids) and (BookTable.library inList readable) and BookTable.visible }
                .map { it.toBookRow() }
        return booksToModels(rows, userId).associateBy { it.id }
    }

    context(_: Transaction)
    private fun row(
        userId: Uuid,
        bookId: Uuid,
    ): UserBookProgressRow? =
        UserBookProgressTable
            .selectAll()
            .where { (UserBookProgressTable.user eq userId) and (UserBookProgressTable.book eq bookId) }
            .firstOrNull()
            ?.toUserBookProgressRow()

    context(_: Transaction)
    private fun durationOfBookIn(
        libraryId: Uuid,
        bookId: Uuid,
    ): Long {
        val total = TrackTable.durationMs.sum()
        val row =
            (BookTable leftJoin TrackTable)
                .select(BookTable.id, total)
                .where { (BookTable.id eq bookId) and (BookTable.library eq libraryId) }
                .groupBy(BookTable.id)
                .firstOrNull() ?: throw ErrorResponse.notFound("Book", bookId)
        // Can be null if the book has no tracks
        return row[total] ?: 0
    }
}
