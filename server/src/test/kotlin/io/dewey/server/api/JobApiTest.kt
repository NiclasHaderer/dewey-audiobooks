package io.dewey.server.api

import io.dewey.client.models.JobType
import io.dewey.client.models.StartJobs
import io.dewey.server.DeweyTest
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.database.tables.BookTable
import io.dewey.server.deweyServer
import io.dewey.server.jobqueue.JobQueue
import io.dewey.server.jobqueue.JobSummary
import io.dewey.server.login
import io.dewey.server.newAuthor
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newSeries
import io.dewey.server.register
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.coroutines.flow.first
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.koin.mp.KoinPlatform.getKoin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.uuid.Uuid

class JobApiTest : DeweyTest() {
    private suspend fun ApplicationTestBuilder.start(
        type: JobType,
        reanalyze: Boolean = false,
        libraryIds: List<Uuid>? = null,
        user: String = "admin",
    ): HttpStatusCode =
        api
            .startJobs(
                StartJobs(type = type, reanalyze = reanalyze, libraryIds = libraryIds),
                bearer(login(user)),
            ).status

    private suspend fun jobsOf(queue: String): List<JobSummary> =
        getKoin()
            .get<JobQueue>()
            .watch(Duration.ZERO)
            .first()
            .changed
            .filter { it.queue == queue }

    @Test
    fun `auto matching queues every unmatched book, author and series of the picked libraries`() =
        deweyServer {
            val picked = newLibrary("picked")
            val other = newLibrary("other")
            newBook("Unmatched", picked)
            val matched = newBook("Matched", picked)
            transaction { BookTable.update({ BookTable.id eq matched }) { it[BookTable.provider] = "audible" } }
            val leaving = newBook("About to be deleted", picked)
            transaction {
                BookTable.update({ BookTable.id eq leaving }) { it[BookTable.deferDeletionUntil] = Clock.System.now() }
            }
            newAuthor("An Author", picked)
            newSeries("A Series", picked)
            newBook("Elsewhere", other)

            assertEquals(HttpStatusCode.Accepted, start(JobType.AUTO_MATCH, libraryIds = listOf(picked)))
            assertEquals(listOf(3), jobsOf("auto-match").map { it.progress.total })
        }

    @Test
    fun `a scan without libraries scans all of them`() =
        deweyServer {
            newLibrary("one")
            newLibrary("two")

            assertEquals(HttpStatusCode.Accepted, start(JobType.SCAN, reanalyze = true))
            assertEquals(
                listOf("one, full reanalysis", "two, full reanalysis"),
                jobsOf("scans").mapNotNull { it.detail }.sorted(),
            )
        }

    @Test
    fun `a library picked twice is scanned once`() =
        deweyServer {
            val library = newLibrary("twice")

            assertEquals(HttpStatusCode.Accepted, start(JobType.SCAN, libraryIds = listOf(library, library)))
            assertEquals(1, jobsOf("scans").size)
        }

    @Test
    fun `an unknown library starts nothing`() =
        deweyServer {
            val known = newLibrary("known")

            assertEquals(HttpStatusCode.NotFound, start(JobType.SCAN, libraryIds = listOf(known, Uuid.random())))
            assertEquals(emptyList(), jobsOf("scans"))
        }

    @Test
    fun `requests that cannot run are refused`() =
        deweyServer {
            assertEquals(HttpStatusCode.BadRequest, start(JobType.FILE_CHANGES))
            assertEquals(HttpStatusCode.BadRequest, start(JobType.AUTO_MATCH, reanalyze = true))
            assertEquals(HttpStatusCode.BadRequest, start(JobType.SCAN, libraryIds = emptyList()))
        }

    @Test
    fun `only admins start jobs`() =
        deweyServer {
            register("listener")

            assertEquals(HttpStatusCode.Forbidden, start(JobType.SCAN, user = "listener"))
        }
}
