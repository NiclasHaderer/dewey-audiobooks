package io.dewey.server.api

import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.openapi.ktor.post
import io.dewey.openapi.ktor.webSocket
import io.dewey.server.file.scanner.LibraryImportPipeline
import io.dewey.server.file.scanner.LibraryRoots
import io.dewey.server.jobqueue.JobChanges
import io.dewey.server.jobqueue.JobQueue
import io.dewey.server.jobqueue.ScanReason
import io.dewey.server.plugins.auth.assertLibraryPermissions
import io.dewey.server.plugins.auth.deweyPrincipal
import io.dewey.server.schedules.AutoMatcher
import io.ktor.server.routing.Routing
import kotlinx.coroutines.launch
import org.koin.ktor.ext.inject
import kotlin.time.Duration.Companion.milliseconds

// A scan finishes a task every few milliseconds, so changes are sent at most this often
private val SEND_INTERVAL = 250.milliseconds

fun Routing.jobRouting() {
    val jobs by inject<JobQueue>()
    val roots by inject<LibraryRoots>()
    val pipeline by inject<LibraryImportPipeline>()
    val autoMatcher by inject<AutoMatcher>()

    post<Api.Jobs, StartJobs, Unit> { _, request ->
        // An access token can be limited to some libraries, also the one of an admin
        val libraryIds = request.libraryIds?.distinct() ?: deweyPrincipal().writableLibraries
        assertLibraryPermissions(*libraryIds.toTypedArray())
        // All looked up first, so an unknown id starts nothing instead of the libraries before it
        val libraries = libraryIds.map { roots.of(it) ?: throw ErrorResponse.notFound("Library", it) }
        for (library in libraries) {
            when (request) {
                is StartJobs.Scan -> pipeline.scan(library.id, ScanReason.REQUESTED, request.reanalyze)
                is StartJobs.AutoMatch -> autoMatcher.matchUnmatched(library)
            }
        }
    }

    webSocket<Api.Jobs.Watch, Unit, JobChanges> {
        val forwarding = launch { jobs.watch(SEND_INTERVAL).collect { send(it) } }
        incoming.collect {}
        forwarding.cancel()
    }
}
