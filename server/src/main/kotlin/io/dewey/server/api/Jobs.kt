package io.dewey.server.api

import io.dewey.openapi.ktor.webSocket
import io.dewey.server.jobqueue.JobChanges
import io.dewey.server.jobqueue.JobQueue
import io.ktor.server.routing.Routing
import kotlinx.coroutines.launch
import org.koin.ktor.ext.inject
import kotlin.time.Duration.Companion.milliseconds

// A scan finishes a task every few milliseconds, so changes are sent at most this often
private val SEND_INTERVAL = 250.milliseconds

fun Routing.jobRouting() {
    val jobs by inject<JobQueue>()

    webSocket<Api.Jobs.Watch, Unit, JobChanges> {
        val forwarding = launch { jobs.watch(SEND_INTERVAL).collect { send(it) } }
        incoming.collect {}
        forwarding.cancel()
    }
}
