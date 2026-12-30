package io.dewey.server.api

import io.dewey.client.models.LibraryPermissionLevel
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ListeningHistoryTest : DeweyTest() {
    @Test
    fun `the history has the time a device listened offline, not the time it was sent`() =
        deweyServer {
            val library = newLibrary("lib", folders = listOf("/media/books"))
            val book = newBook("Dune", library)
            repeat(3) { newTrack("t$it", "/media/books/dune/$it.mp3", book, library, trackNr = it + 1) }
            val listener = bearer(registerWithAccess("listener", library, LibraryPermissionLevel.READONLY))
            val start = Instant.fromEpochMilliseconds(Clock.System.now().toEpochMilliseconds()) - 40.minutes
            val session =
                ListeningSession(
                    id = Uuid.random(),
                    startedAt = start,
                    endedAt = start + 10.minutes,
                    startPositionMs = 1_000,
                    endPositionMs = 50_000,
                    listenedMs = 9.minutes.inWholeMilliseconds,
                )
            val update =
                ProgressUpdate(
                    at = session.endedAt,
                    positionMs = session.endPositionMs,
                    sessions = listOf(session),
                )
            api.setBookProgress(book, library, update, listener)

            val saved =
                api
                    .getListeningHistory(headers = listener)
                    .body()
                    .items
                    .single()
            assertEquals("Dune", saved.book?.title)
            assertEquals(session, saved.session)
        }
}
