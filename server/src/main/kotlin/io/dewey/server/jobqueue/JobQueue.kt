package io.dewey.server.jobqueue

import io.dewey.openapi.serializion.kotlin.OpenApiJson
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val log = logger {}

/**
 * Runs on the default Exposed database, which must already be migrated. Recovers the tasks the previous process left
 * running before any queue starts, so constructing it blocks on the database. Handlers run in [parentScope] until
 * [close].
 */
class JobQueue(
    parentScope: CoroutineScope,
    queues: List<Queue<*, *>>,
) {
    private val queues = queues.associateBy { it.name }
    private val store = JobStore(this.queues.mapValues { it.value.keepLast })
    private val board = ProgressBoard()
    private val job = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + job)
    private val dispatchers = this.queues.mapValues { Dispatcher(it.value) }

    init {
        require(this.queues.size == queues.size) {
            "Queue names must be unique, got ${queues.groupBy { it.name }.filterValues { it.size > 1 }.keys} twice"
        }
        store.recoverInterrupted()
        dispatchers.values.forEach { it.start() }
    }

    suspend fun <P, R> submit(
        queue: Queue<P, R>,
        tasks: List<P>,
        dedupKey: String? = null,
    ): JobHandle<R> {
        requireOwn(queue)
        val payloads = tasks.map { OpenApiJson.encodeToJsonElement(queue.payloadSerializer, it) }
        val submitted = store.submit(queue.name, dedupKey, payloads)
        if (submitted.status == JobStatus.ACTIVE) dispatchers.getValue(queue.name).signal()
        return JobHandle(submitted.jobId, queue.resultSerializer, store, board)
    }

    /** Null once the job has been pruned. */
    suspend fun <R> getJob(
        queue: Queue<*, R>,
        jobId: Long,
    ): JobHandle<R>? {
        requireOwn(queue)
        val jobQueue = store.queueOf(jobId) ?: return null
        require(jobQueue == queue.name) { "Job $jobId belongs to queue $jobQueue, not ${queue.name}" }
        return JobHandle(jobId, queue.resultSerializer, store, board)
    }

    /** Running handlers are cancelled and their tasks stay RUNNING until the next start marks them interrupted. */
    suspend fun close() = job.cancelAndJoin()

    private fun requireOwn(queue: Queue<*, *>) =
        require(queues[queue.name] === queue) { "Queue ${queue.name} was not passed to this JobQueue" }

    private inner class Dispatcher<P, R>(
        private val queue: Queue<P, R>,
    ) {
        private val wake = Channel<Unit>(Channel.CONFLATED)

        fun signal() {
            wake.trySend(Unit)
        }

        fun start() = repeat(queue.concurrency) { scope.launch { work() } }

        // A signal wakes one idle worker, which passes it on after each claim, so every idle worker wakes up as long
        // as there are tasks left to claim
        private suspend fun work() {
            while (true) {
                val task = retrying("claim a task of queue ${queue.name}") { store.claim(queue.name) }
                if (task == null) {
                    wake.receive()
                    continue
                }
                signal()
                val result = run(task)
                val transition = retrying("record the outcome of task ${task.id}") { store.complete(task, result) }
                board.publish(transition.progress)
                transition.promoted?.let(board::publish)
            }
        }

        private suspend fun run(task: ClaimedTask): TaskResult =
            try {
                val payload = OpenApiJson.decodeFromJsonElement(queue.payloadSerializer, task.payload)
                val result = queue.handler(payload)
                TaskResult.Succeeded(OpenApiJson.encodeToJsonElement(queue.resultSerializer, result))
            } catch (e: Throwable) {
                // Cancelled by close: the task stays RUNNING and the next startup marks it interrupted. A handler
                // that throws a CancellationException of its own, such as a timeout, has failed like any other.
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                TaskResult.Failed(e.message ?: e.toString())
            }
    }
}

// The queue's writes only fail when the database does, and giving up would leave a task RUNNING and its whole
// queue stalled until the next restart, so they are retried for as long as the queue is open
private suspend fun <T> retrying(
    action: String,
    write: suspend () -> T,
): T {
    var backoff = 100.milliseconds
    while (true) {
        try {
            return write()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn(e) { "Could not $action, retrying in $backoff" }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(30.seconds)
        }
    }
}
