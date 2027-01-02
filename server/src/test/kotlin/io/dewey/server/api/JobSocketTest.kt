package io.dewey.server.api

import io.dewey.auth.interactions.SESSION_COOKIE
import io.dewey.client.ApiSocket
import io.dewey.client.models.AccessTokenPermissions
import io.dewey.client.models.CreateAccessToken
import io.dewey.client.models.JobChanges
import io.dewey.client.models.JobKindScan
import io.dewey.client.models.JobStatus
import io.dewey.client.models.JobSummary
import io.dewey.client.models.TaskError
import io.dewey.client.models.TaskSubjectFile
import io.dewey.openapi.serializion.kotlin.OpenApiJson
import io.dewey.server.DeweyTest
import io.dewey.server.TEST_PASSWORD
import io.dewey.server.TestDeweyClient
import io.dewey.server.api
import io.dewey.server.bearer
import io.dewey.server.deweyServer
import io.dewey.server.jobqueue.JobKind
import io.dewey.server.jobqueue.JobQueue
import io.dewey.server.jobqueue.Queue
import io.dewey.server.jobqueue.ScanReason
import io.dewey.server.jobqueue.TaskSubject
import io.dewey.server.login
import io.dewey.server.register
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.koin.mp.KoinPlatform.getKoin
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import io.dewey.client.models.ScanReason as ClientScanReason

class JobSocketTest : DeweyTest() {
    private suspend fun ApplicationTestBuilder.jobs(
        token: String,
        block: suspend ApiSocket<Nothing, JobChanges>.() -> Unit,
    ) = jobs(bearer(token), block)

    private suspend fun ApplicationTestBuilder.jobs(
        headers: Headers,
        block: suspend ApiSocket<Nothing, JobChanges>.() -> Unit,
    ) {
        val http =
            createClient {
                install(WebSockets) { contentConverter = KotlinxWebsocketSerializationConverter(OpenApiJson) }
            }
        val socket = TestDeweyClient(http).watchJobs(headers = headers)
        try {
            socket.block()
        } finally {
            socket.close()
        }
    }

    private suspend fun ApiSocket<Nothing, JobChanges>.next(): List<JobSummary> =
        withTimeout(5.seconds) { incoming.first() }.changed

    @Test
    fun `an admin is sent the running jobs, then each change until they finish`() =
        deweyServer {
            val gate = CompletableDeferred<Unit>()
            val gated = Queue("gated", concurrency = 1) { _: Int -> gate.await() }
            val running =
                getKoin().get<JobQueue>().submit(JobKind.AutoMatch(null, rematch = false), gated, listOf(1, 2))

            jobs(login("admin")) {
                val snapshot = next().single { it.progress.jobId == running.id }
                assertEquals(JobStatus.ACTIVE, snapshot.progress.status)

                gate.complete(Unit)
                var latest = snapshot
                while (latest.progress.status != JobStatus.SUCCEEDED) {
                    latest = next().singleOrNull { it.progress.jobId == running.id } ?: latest
                }
                assertEquals(2, latest.progress.succeeded)
            }
        }

    @Test
    fun `a job and its failed tasks name what they worked on`() =
        deweyServer {
            val libraryId = Uuid.random()
            val failing =
                Queue<String, Unit>(
                    "failing",
                    concurrency = 1,
                    subject = { TaskSubject.File(libraryId, it) },
                ) { throw IOException("Could not read") }
            val job =
                getKoin()
                    .get<JobQueue>()
                    .submit(
                        JobKind.Scan(libraryId, reanalyze = true, ScanReason.SCHEDULE),
                        failing,
                        listOf("/books/a.mp3"),
                    )
            job.progress.first { it.status.isFinished }

            jobs(login("admin")) {
                val summary = next().single { it.progress.jobId == job.id }
                assertEquals(JobKindScan(libraryId, reason = ClientScanReason.SCHEDULE, reanalyze = true), summary.kind)
                assertEquals(
                    listOf(TaskError("Could not read", TaskSubjectFile(libraryId, "/books/a.mp3"))),
                    summary.errors,
                )
            }
        }

    @Test
    fun `the access cookie alone does not open a socket`() =
        deweyServer {
            val cookie = headersOf(HttpHeaders.Cookie, "$SESSION_COOKIE=${login("admin")}")
            assertFails { jobs(cookie) { next() } }
        }

    @Test
    fun `anyone but an admin is turned away`() =
        deweyServer {
            register("listener")
            val login = bearer(login("admin"))

            jobs(accessToken(login, isAdmin = true)) { next() }
            assertFails("without credentials") { jobs(Headers.Empty) { next() } }
            assertFails("as a user who is no admin") { jobs(login("listener")) { next() } }
            assertFails("with an access token without admin rights") {
                jobs(accessToken(login, isAdmin = false)) { next() }
            }
        }

    private suspend fun ApplicationTestBuilder.accessToken(
        login: Headers,
        isAdmin: Boolean,
    ) = api
        .createAccessToken(
            CreateAccessToken(
                name = "jobs $isAdmin",
                permissions = AccessTokenPermissions(isAdmin = isAdmin),
                password = TEST_PASSWORD,
            ),
            login,
        ).body()
        .token
}
