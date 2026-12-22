package io.dewey.server.api

import io.dewey.client.models.AccessTokenLibrary
import io.dewey.client.models.AccessTokenPermissions
import io.dewey.client.models.CreateAccessToken
import io.dewey.client.models.LibraryPermissionLevel
import io.dewey.client.models.StartJobs
import io.dewey.client.models.StartJobsAutoMatch
import io.dewey.client.models.StartJobsScan
import io.dewey.server.DeweyTest
import io.dewey.server.TEST_PASSWORD
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.database.tables.BookTable
import io.dewey.server.deweyServer
import io.dewey.server.jobqueue.JobKind
import io.dewey.server.jobqueue.JobQueue
import io.dewey.server.jobqueue.JobSummary
import io.dewey.server.jobqueue.ScanReason
import io.dewey.server.login
import io.dewey.server.newAuthor
import io.dewey.server.newBook
import io.dewey.server.newLibrary
import io.dewey.server.newSeries
import io.dewey.server.register
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.coroutines.delay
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
        request: StartJobs,
        user: String = "admin",
    ): HttpStatusCode = api.startJobs(request, bearer(login(user))).status

    private suspend fun jobs(): List<JobSummary> =
        getKoin()
            .get<JobQueue>()
            .watch(Duration.ZERO)
            .first()
            .changed

    private suspend fun scans() = jobs().map { it.kind }.filterIsInstance<JobKind.Scan>()

    // An auto match looks its items up once it runs
    private suspend fun finishedAutoMatches(): List<JobSummary> {
        repeat(500) {
            val matches = jobs().filter { it.kind is JobKind.AutoMatch }
            if (matches.all { it.progress.status.isFinished }) return matches
            delay(10)
        }
        error("The auto matches did not finish")
    }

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

            assertEquals(HttpStatusCode.Accepted, start(StartJobsAutoMatch(listOf(picked))))
            assertEquals(
                listOf(JobKind.AutoMatch(picked) to 3),
                finishedAutoMatches().map { it.kind to it.progress.total },
            )
        }

    @Test
    fun `a scan without libraries scans all of them`() =
        deweyServer {
            val one = newLibrary("one")
            val two = newLibrary("two")

            assertEquals(HttpStatusCode.Accepted, start(StartJobsScan(reanalyze = true)))
            assertEquals(
                setOf(one, two),
                scans().filter { it.reanalyze && it.reason == ScanReason.REQUESTED }.map { it.libraryId }.toSet(),
            )
        }

    @Test
    fun `a library picked twice is scanned once`() =
        deweyServer {
            val library = newLibrary("twice")

            assertEquals(HttpStatusCode.Accepted, start(StartJobsScan(listOf(library, library), reanalyze = false)))
            assertEquals(1, scans().size)
        }

    @Test
    fun `an unknown library starts nothing`() =
        deweyServer {
            val known = newLibrary("known")

            assertEquals(HttpStatusCode.NotFound, start(StartJobsScan(listOf(known, Uuid.random()), reanalyze = false)))
            assertEquals(emptyList(), scans())
        }

    @Test
    fun `a request without libraries is refused`() =
        deweyServer {
            assertEquals(HttpStatusCode.BadRequest, start(StartJobsScan(emptyList(), reanalyze = false)))
        }

    @Test
    fun `only admins start jobs`() =
        deweyServer {
            register("listener")

            assertEquals(HttpStatusCode.Forbidden, start(StartJobsScan(reanalyze = false), user = "listener"))
        }

    @Test
    fun `an admin token limited to some libraries starts jobs in those only`() =
        deweyServer {
            val writable = newLibrary("writable")
            val readable = newLibrary("readable")
            val hidden = newLibrary("hidden")
            val permissions =
                AccessTokenPermissions(
                    isAdmin = true,
                    libraries =
                        listOf(
                            AccessTokenLibrary(writable, LibraryPermissionLevel.READ_WRITE),
                            AccessTokenLibrary(readable, LibraryPermissionLevel.READONLY),
                        ),
                )
            val create = CreateAccessToken(name = "limited", permissions = permissions, password = TEST_PASSWORD)
            val token = bearer(api.createAccessToken(create, bearer(login("admin"))).body().token)

            suspend fun scan(vararg libraries: Uuid) =
                api.startJobs(StartJobsScan(libraries.toList().ifEmpty { null }, reanalyze = false), token).status

            assertEquals(HttpStatusCode.NotFound, scan(hidden))
            assertEquals(HttpStatusCode.Forbidden, scan(readable))
            assertEquals(emptyList(), scans())
            assertEquals(HttpStatusCode.Accepted, scan())
            assertEquals(listOf(writable), scans().map { it.libraryId })
        }
}
