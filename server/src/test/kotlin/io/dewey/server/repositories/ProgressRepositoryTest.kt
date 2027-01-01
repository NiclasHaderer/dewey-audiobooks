package io.dewey.server.repositories

import io.dewey.models.AppSettingsUpdate
import io.dewey.models.LibraryPermissionLevel
import io.dewey.models.ListeningSession
import io.dewey.models.PlayStatus
import io.dewey.openapi.common.Patch
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.DeweyTest
import io.dewey.server.database.tables.BookTable
import io.dewey.server.database.tables.LibraryTable
import io.dewey.server.database.tables.UserBookProgressRow
import io.dewey.server.database.tables.UserBookProgressTable
import io.dewey.server.database.tables.insert
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newTrack
import io.dewey.server.newUser
import io.dewey.server.plugins.auth.DeweyPrincipalImpl
import kotlinx.datetime.TimeZone
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.koin.mp.KoinPlatform.getKoin
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ProgressRepositoryTest : DeweyTest() {
    private val progressRepository by lazy { getKoin().get<ProgressRepository>() }
    private val settingsRepository by lazy { getKoin().get<SettingsRepository>() }
    private val bookRepository by lazy { getKoin().get<BookRepository>() }
    private val seriesRepository by lazy { getKoin().get<SeriesRepository>() }
    private val genreRepository by lazy { getKoin().get<GenreRepository>() }
    private val narratorRepository by lazy { getKoin().get<NarratorRepository>() }

    private lateinit var libId: Uuid
    private lateinit var userId: Uuid
    private lateinit var bookId: Uuid

    /** newTrack seeds 60_000 ms per track, so three tracks make a three minute book. */
    private val durationMs = 180_000L

    private fun principal(user: Uuid) = DeweyPrincipalImpl(user, accessToken = null)

    @BeforeTest
    fun seed() {
        libId = newLibrary("lib", folders = listOf("/media/books"))
        userId = newUser("listener", libraries = mapOf(libId to LibraryPermissionLevel.READONLY))
        bookId = newBook("Dune", libId, narrators = listOf("Simon Vance"), genres = listOf("Sci-Fi"))
        repeat(3) { newTrack("t$it", "/media/books/dune/$it.mp3", bookId, libId, trackNr = it + 1) }
    }

    @Test
    fun `upsert stores a resume position that reads back`() {
        savePosition(42_000)

        val progress = progressOf()
        assertEquals(42_000, progress.positionMs)
        assertEquals(durationMs, progress.durationMs)
        assertEquals(PlayStatus.IN_PROGRESS, progress.status)
    }

    @Test
    fun `a book with no progress row reads back as unplayed`() {
        val progress = progressOf()
        assertEquals(0, progress.positionMs)
        assertEquals(durationMs, progress.durationMs)
        assertEquals(PlayStatus.UNPLAYED, progress.status)
    }

    @Test
    fun `crossing the finished threshold marks the book listened`() {
        savePosition(durationMs - 40_000)
        assertEquals(PlayStatus.IN_PROGRESS, progressOf().status)

        savePosition(durationMs - 20_000)
        assertEquals(PlayStatus.FINISHED, progressOf().status)
    }

    @Test
    fun `seeking back out of the finished window resumes the book`() {
        savePosition(durationMs)
        assertEquals(PlayStatus.FINISHED, progressOf().status)

        savePosition(10_000)
        assertEquals(PlayStatus.IN_PROGRESS, progressOf().status)
    }

    @Test
    fun `marking a book keeps the listener's place`() {
        savePosition(42_000)

        progressRepository.setFinished(userId, libId, bookId, finished = true)
        val listened = progressOf()
        assertEquals(PlayStatus.FINISHED, listened.status)
        assertEquals(42_000, listened.positionMs, "marking finished must not move the position")

        progressRepository.setFinished(userId, libId, bookId, finished = false)
        val unlistened = progressOf()
        assertEquals(PlayStatus.IN_PROGRESS, unlistened.status)
        assertEquals(42_000, unlistened.positionMs, "changing your mind must give the place back")
    }

    @Test
    fun `writing position zero is the reset`() {
        savePosition(42_000)
        progressRepository.setDismissed(userId, libId, bookId, dismissed = true)

        savePosition(0)

        val reset = progressOf()
        assertEquals(0, reset.positionMs)
        assertEquals(PlayStatus.UNPLAYED, reset.status)
        assertTrue(
            progressRepository.continueListening(principal(userId), 10).isEmpty(),
            "nothing to continue at zero",
        )
    }

    @Test
    fun `mark listened works on a book that was never opened`() {
        progressRepository.setFinished(userId, libId, bookId, finished = true)
        assertEquals(PlayStatus.FINISHED, progressOf().status)
        assertTrue(progressRepository.continueListening(principal(userId), limit = 10).isEmpty())
    }

    @Test
    fun `dismissal hides a book from continue listening but keeps it resumable`() {
        savePosition(42_000)
        assertEquals(listOf(bookId), progressRepository.continueListening(principal(userId), 10).map { it.id })

        progressRepository.setDismissed(userId, libId, bookId, dismissed = true)
        assertTrue(progressRepository.continueListening(principal(userId), 10).isEmpty())
        assertEquals(42_000, progressOf().positionMs)

        progressRepository.setDismissed(userId, libId, bookId, dismissed = false)
        assertEquals(listOf(bookId), progressRepository.continueListening(principal(userId), 10).map { it.id })
    }

    @Test
    fun `playing a dismissed book brings it back into continue listening`() {
        savePosition(42_000)
        progressRepository.setDismissed(userId, libId, bookId, dismissed = true)
        assertTrue(progressRepository.continueListening(principal(userId), 10).isEmpty())

        savePosition(50_000)
        assertEquals(listOf(bookId), progressRepository.continueListening(principal(userId), 10).map { it.id })
    }

    @Test
    fun `progress older than the listener's own window drops out of continue listening`() {
        val other = newUser("other", libraries = mapOf(libId to LibraryPermissionLevel.READONLY))
        settingsRepository.update(userId, AppSettingsUpdate(continueListeningWeeks = Patch.Set(2)))
        for (user in listOf(userId, other)) {
            progressRepository.upsert(user, libId, bookId, 42_000, Clock.System.now(), sessions = emptyList())
        }
        backdate(bookId, Clock.System.now() - WEEK * 3)

        assertEquals(listOf(bookId), progressRepository.continueListening(principal(other), 10).map { it.id })
        assertTrue(progressRepository.continueListening(principal(userId), 10).isEmpty())
        assertEquals(42_000, progressOf().positionMs)
    }

    @Test
    fun `a session that goes on stays one entry in the history`() {
        val start = Clock.System.now() - 10.minutes
        val session = ListeningSession(Uuid.random(), start, start + 1.minutes, 0, 60_000, 60_000)
        val later = session.copy(endedAt = start + 5.minutes, endPositionMs = 150_000, listenedMs = 150_000)

        for (update in listOf(session, later)) {
            progressRepository.upsert(
                userId,
                libId,
                bookId,
                update.endPositionMs,
                at = update.endedAt,
                sessions = listOf(update),
            )
        }

        val entry = progressRepository.history(principal(userId), limit = 10, offset = 0).single()
        assertEquals(bookId, entry.book?.id)
        assertEquals(150_000, entry.session.endPositionMs)
        assertEquals(150_000, entry.session.listenedMs)
        assertEquals(1, progressRepository.historyTotal(principal(userId)))
    }

    @Test
    fun `a position kept offline does not replace a newer one, but its session is in the history`() {
        savePosition(90_000)
        val start = Clock.System.now() - 60.minutes
        val offline = ListeningSession(Uuid.random(), start, start + 1.minutes, 0, 60_000, 60_000)

        progressRepository.upsert(userId, libId, bookId, 60_000, at = offline.endedAt, sessions = listOf(offline))

        assertEquals(90_000, progressOf().positionMs)
        assertEquals(1, progressRepository.historyTotal(principal(userId)))
    }

    @Test
    fun `the time listened stays when the book or its library is deleted`() {
        val otherLib = newLibrary("other", folders = listOf("/media/other"))
        val otherBook = newBook("Emma", otherLib)
        val listener =
            newUser("reader", libraries = listOf(libId, otherLib).associateWith { LibraryPermissionLevel.READONLY })
        val start = Clock.System.now() - 10.minutes
        for ((library, book) in listOf(libId to bookId, otherLib to otherBook)) {
            val session = ListeningSession(Uuid.random(), start, start + 1.minutes, 0, 60_000, 60_000)
            progressRepository.upsert(listener, library, book, 60_000, session.endedAt, listOf(session))
        }

        transaction {
            BookTable.deleteWhere { BookTable.id eq bookId }
            LibraryTable.deleteWhere { LibraryTable.id eq otherLib }
        }

        val history = progressRepository.history(principal(listener), limit = 10, offset = 0)
        assertEquals(listOf(null, null), history.map { it.book })
        assertEquals(
            120_000,
            progressRepository.listeningDays(principal(listener), TimeZone.UTC).sumOf { it.listenedMs },
        )
    }

    @Test
    fun `a book whose files are gone is not offered, but the time listened to it stays`() {
        val emma = newBook("Emma", libId)
        val start = Clock.System.now() - 10.minutes
        val session = ListeningSession(Uuid.random(), start, start + 1.minutes, 0, 60_000, 60_000)
        savePosition(60_000, emma)
        progressRepository.upsert(userId, libId, bookId, 60_000, Clock.System.now(), listOf(session))
        assertEquals(bookId, progressRepository.continueListening(principal(userId), limit = 1).single().id)

        transaction { BookTable.update({ BookTable.id eq bookId }) { it[deferDeletionUntil] = Clock.System.now() } }

        assertEquals(emma, progressRepository.continueListening(principal(userId), limit = 1).single().id)
        val entry = progressRepository.history(principal(userId), limit = 10, offset = 0).single()
        assertEquals(null, entry.book)
        assertEquals(60_000, entry.session.listenedMs)
    }

    @Test
    fun `a progress row pointing outside the readable libraries surfaces nothing`() {
        val otherLib = newLibrary("other", folders = listOf("/media/other"))
        val otherBook = newBook("Top Secret", otherLib)
        repeat(3) { newTrack("s$it", "/media/other/$it.mp3", otherBook, otherLib, trackNr = it + 1) }

        // Forge the row the book-in-library check normally prevents
        transaction {
            UserBookProgressTable.insert(
                UserBookProgressRow(
                    user = userId,
                    book = otherBook,
                    library = libId,
                    positionMs = 42_000,
                    updatedAt = Clock.System.now(),
                    finishedAt = null,
                    dismissedAt = null,
                ),
            )
        }

        assertTrue(
            progressRepository.continueListening(principal(userId), 10).none { it.id == otherBook },
            "a book outside the readable libraries must never be resolved",
        )
    }

    @Test
    fun `a book reached through the wrong library is rejected`() {
        val otherLib = newLibrary("other", folders = listOf("/media/other"))
        val otherBook = newBook("Elsewhere", otherLib)

        // The library id in the URL is one the caller may read, so only the book-to-library check catches this
        assertFailsWith<ErrorResponse> { savePosition(1_000, otherBook) }
    }

    @Test
    fun `book duration and status show up wherever a book is returned`() {
        savePosition(42_000)

        val listed = bookRepository.getAll(userId, listOf(libId), SortOrder.ASC, 20, 0).single { it.id == bookId }
        assertEquals(durationMs, listed.durationMs)
        assertEquals(42_000, listed.positionMs)
        assertEquals(PlayStatus.IN_PROGRESS, listed.status)

        val detailed = bookRepository.get(userId, bookId, libId)
        assertEquals(PlayStatus.IN_PROGRESS, detailed.status)

        val viaGenre = genreRepository.get(userId, "Sci-Fi", libId).books.single { it.id == bookId }
        assertEquals(PlayStatus.IN_PROGRESS, viaGenre.status)
        assertEquals(durationMs, viaGenre.durationMs)

        val viaNarrator = narratorRepository.get(userId, "Simon Vance", libId).books.single { it.id == bookId }
        assertEquals(PlayStatus.IN_PROGRESS, viaNarrator.status)
    }

    @Test
    fun `progress from another user is not visible`() {
        val other = newUser("other", libraries = mapOf(libId to LibraryPermissionLevel.READONLY))
        savePosition(42_000)

        assertEquals(PlayStatus.UNPLAYED, bookRepository.get(other, bookId, libId).status)
        assertTrue(progressRepository.continueListening(principal(other), 10).isEmpty())
    }

    private fun savePosition(
        positionMs: Long,
        book: Uuid = bookId,
    ) = progressRepository.upsert(userId, libId, book, positionMs, Clock.System.now(), sessions = emptyList())

    /** Progress has no read endpoint of its own; it is read off the book. */
    private fun progressOf(book: Uuid = bookId) = bookRepository.get(userId, book, libId)

    private fun backdate(
        book: Uuid,
        to: Instant,
    ) = transaction {
        UserBookProgressTable.update({ UserBookProgressTable.book eq book }) { it[updatedAt] = to }
    }

    private companion object {
        val WEEK: Duration = 7.days
    }
}
