package io.dewey.server.api

import io.dewey.models.Book
import io.dewey.models.ListenedBook
import io.dewey.models.ListeningDay
import io.dewey.models.ListeningHistoryEntry
import io.dewey.models.PaginatedResponse
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.openapi.ktor.get
import io.dewey.openapi.ktor.put
import io.dewey.server.plugins.auth.deweyPrincipal
import io.dewey.server.repositories.ProgressRepository
import io.ktor.server.routing.Routing
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.IllegalTimeZoneException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import org.koin.ktor.ext.inject
import kotlin.time.Instant

fun Routing.progressRouting() {
    val progressRepository by inject<ProgressRepository>()

    put<Api.Libraries.Id.Books.Id.Progress, ProgressUpdate, Unit> { route, body ->
        progressRepository.upsert(
            deweyPrincipal().userId,
            route.libraryId,
            route.id,
            body.positionMs,
            body.at,
            body.sessions,
        )
    }

    put<Api.Libraries.Id.Books.Id.Progress.Finished, SetFinished, Unit> { route, body ->
        progressRepository.setFinished(deweyPrincipal().userId, route.libraryId, route.id, body.finished)
    }

    put<Api.Libraries.Id.Books.Id.Progress.Dismissed, SetDismissed, Unit> { route, body ->
        progressRepository.setDismissed(deweyPrincipal().userId, route.libraryId, route.id, body.dismissed)
    }

    // Cross-library on purpose
    get<Api.Me.ContinueListening, List<Book>> { route ->
        progressRepository.continueListening(deweyPrincipal(), route.limit)
    }

    get<Api.Me.NextInSeries, List<Book>> { route ->
        progressRepository.nextInSeries(deweyPrincipal(), route.limit)
    }

    get<Api.Me.History, PaginatedResponse<ListeningHistoryEntry>> { route ->
        val principal = deweyPrincipal()
        val timeZone = timeZone(route.timeZone)
        val from = route.day?.atStartOfDayIn(timeZone)
        val to = route.day?.endIn(timeZone)
        PaginatedResponse(
            items = progressRepository.history(principal, route.limit, route.offset, from, to),
            total = progressRepository.historyTotal(principal, from, to),
            limit = route.limit,
            offset = route.offset,
        )
    }

    get<Api.Me.ListeningDays, List<ListeningDay>> { route ->
        progressRepository.listeningDays(deweyPrincipal(), timeZone(route.timeZone))
    }

    get<Api.Me.ListenedBooks, List<ListenedBook>> { route ->
        val timeZone = timeZone(route.timeZone)
        progressRepository.listenedBooks(
            deweyPrincipal(),
            route.limit,
            from = route.from?.atStartOfDayIn(timeZone),
            to = route.to?.endIn(timeZone),
        )
    }
}

private fun LocalDate.endIn(timeZone: TimeZone): Instant = plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)

private fun timeZone(id: String): TimeZone =
    try {
        TimeZone.of(id)
    } catch (_: IllegalTimeZoneException) {
        throw ErrorResponse.userError("Unknown time zone '$id', use a name like Europe/Vienna")
    }
