package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.ListeningDay
import io.dewey.client.models.ListeningSession
import io.dewey.client.models.ProgressUpdate
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newTrack
import io.dewey.server.registerWithAccess
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

class ListeningDaysTest : DeweyTest() {
    @Test
    fun `a day starts and ends at midnight in the time zone of the listener`() =
        deweyServer {
            val library = newLibrary("lib", folders = listOf("/media/books"))
            val book = newBook("Dune", library)
            newTrack("t", "/media/books/dune/1.mp3", book, library, trackNr = 1)
            val listener = bearer(registerWithAccess("listener", library, LibraryPermissionLevel.READONLY))
            val day = Clock.System.todayIn(TimeZone.of(ZONE)).minus(3, DateTimeUnit.DAY)
            val midnight = day.atStartOfDayIn(TimeZone.of(ZONE))
            val yearsAgo = day.minus(3, DateTimeUnit.YEAR)
            val starts =
                listOf(yearsAgo.atStartOfDayIn(TimeZone.of(ZONE)), midnight - 1.minutes, midnight, midnight + 22.hours)
            val sessions =
                starts.map {
                    ListeningSession(
                        id = Uuid.random(),
                        startedAt = it,
                        endedAt = it + 1.minutes,
                        startPositionMs = 0,
                        endPositionMs = 10_000,
                        listenedMs = 60_000,
                    )
                }
            val update = ProgressUpdate(at = Clock.System.now(), positionMs = 10_000, sessions = sessions)
            api.setBookProgress(book, library, update, listener)

            assertEquals(
                listOf(
                    ListeningDay(yearsAgo, 60_000),
                    ListeningDay(day.minus(1, DateTimeUnit.DAY), 60_000),
                    ListeningDay(day, 120_000),
                ),
                api.getListeningDays(timeZone = ZONE, headers = listener).body(),
            )
            val ofDay = api.getListeningHistory(from = day, to = day, timeZone = ZONE, headers = listener).body()
            assertEquals(starts.drop(2).reversed(), ofDay.items.map { it.session.startedAt })
            assertEquals(2, ofDay.total)
            assertEquals(
                HttpStatusCode.BadRequest,
                api.getListeningDays(timeZone = "Middle/Earth", headers = listener).status,
            )
        }

    private companion object {
        const val ZONE = "Pacific/Auckland"
    }
}
