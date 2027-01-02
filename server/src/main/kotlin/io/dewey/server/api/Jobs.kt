package io.dewey.server.api

import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.openapi.ktor.get
import io.dewey.openapi.ktor.post
import io.dewey.openapi.ktor.put
import io.dewey.openapi.ktor.webSocket
import io.dewey.server.file.scanner.LibraryImportPipeline
import io.dewey.server.file.scanner.LibraryRoots
import io.dewey.server.jobqueue.JobChanges
import io.dewey.server.jobqueue.JobQueue
import io.dewey.server.jobqueue.ScanReason
import io.dewey.server.schedules.AutoMatcher
import io.dewey.server.schedules.ScanSchedule
import io.ktor.server.routing.Routing
import kotlinx.coroutines.launch
import org.koin.ktor.ext.inject
import java.time.ZoneId
import kotlin.time.Duration.Companion.milliseconds

// A scan finishes a task every few milliseconds, so changes are sent at most this often
private val SEND_INTERVAL = 250.milliseconds

fun Routing.jobRouting() {
    val jobs by inject<JobQueue>()
    val roots by inject<LibraryRoots>()
    val pipeline by inject<LibraryImportPipeline>()
    val autoMatcher by inject<AutoMatcher>()
    val schedule by inject<ScanSchedule>()

    post<Api.Jobs, StartJobs, Unit> { _, request ->
        // All looked up first, so an unknown id starts nothing instead of the libraries before it
        val libraries =
            request.libraryIds?.distinct()?.map { roots.of(it) ?: throw ErrorResponse.notFound("Library", it) }
                ?: roots.all()
        for (library in libraries) {
            when (request) {
                is StartJobs.Scan -> pipeline.scan(library.id, ScanReason.REQUESTED, request.reanalyze)
                is StartJobs.AutoMatch -> autoMatcher.match(library, request.rematch)
            }
        }
    }

    get<Api.Jobs.Schedule, JobSchedule> { schedule.toResponse() }

    put<Api.Jobs.Schedule, UpdateJobSchedule, JobSchedule> { _, update ->
        schedule.change(update.scanCron)
        schedule.toResponse()
    }

    get<Api.Jobs.Schedule.Preview, JobSchedulePreview> { JobSchedulePreview(schedule.nextRun(it.scanCron)) }

    webSocket<Api.Jobs.Watch, Unit, JobChanges> {
        val forwarding = launch { jobs.watch(SEND_INTERVAL).collect { send(it) } }
        incoming.collect {}
        forwarding.cancel()
    }
}

private fun ScanSchedule.toResponse(): JobSchedule {
    val cron = cron
    return JobSchedule(cron, nextScanAt = cron?.let(::nextRun), timeZone = ZoneId.systemDefault().id)
}
