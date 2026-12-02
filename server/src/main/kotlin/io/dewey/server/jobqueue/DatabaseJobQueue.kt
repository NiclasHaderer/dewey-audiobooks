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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val log = logger {}

internal class DatabaseJobQueue(
    parentScope: CoroutineScope,
    queues: List<QueueDefinition<*, *>>,
) : JobQueue {
    private val definitions = queues.associateBy { it.name }
    private val store = JobStore(definitions.mapValues { it.value.keepLast })
    private val board = ProgressBoard()
    private val job = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + job)
    private val dispatchers = definitions.mapValues { Dispatcher(it.value) }

    init {
        store.recoverInterrupted()
        dispatchers.values.forEach { it.start() }
    }

    override suspend fun <P, R> submit(
        queue: String,
        tasks: List<P>,
        dedupKey: String?,
    ): JobHandle<R> {
        val definition = definition<P, R>(queue)
        val payloads = tasks.map { OpenApiJson.encodeToJsonElement(definition.payloadSerializer, it) }
        val submitted = store.submit(queue, dedupKey, payloads)
        if (submitted.status == JobStatus.ACTIVE) dispatchers.getValue(queue).signal()
        return Handle(submitted.jobId, definition)
    }

    override suspend fun <R> getJob(jobId: Long): JobHandle<R>? {
        val queue = store.queueOf(jobId) ?: return null
        return Handle(jobId, definition<Any?, R>(queue))
    }

    override fun close() {
        runBlocking { job.cancelAndJoin() }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <P, R> definition(queue: String): QueueDefinition<P, R> =
        requireNotNull(definitions[queue]) {
            "Queue $queue is not declared, declare it in JobQueue.open. Declared queues: ${definitions.keys}"
        } as QueueDefinition<P, R>

    private fun publish(transition: Transition) {
        board.publish(transition.progress)
        transition.promoted?.let(board::publish)
    }

    private inner class Dispatcher<P, R>(
        private val definition: QueueDefinition<P, R>,
    ) {
        private val wake = Channel<Unit>(Channel.CONFLATED)

        // Only the dispatcher loop acquires, and only after it saw a free permit, so acquire never suspends
        private val slots = Semaphore(definition.concurrency)

        fun signal() {
            wake.trySend(Unit)
        }

        fun start() {
            signal()
            scope.launch { for (signal in wake) claimIntoFreeSlots() }
        }

        private suspend fun claimIntoFreeSlots() {
            while (true) {
                val free = slots.availablePermits
                if (free == 0) return
                val claimed = retrying("claim tasks of queue ${definition.name}") { store.claim(definition.name, free) }
                for (task in claimed) {
                    slots.acquire()
                    scope.launch {
                        try {
                            val result = run(task)
                            publish(retrying("record the outcome of task ${task.id}") { store.complete(task, result) })
                        } finally {
                            slots.release()
                            signal()
                        }
                    }
                }
                if (claimed.size < free) return
            }
        }

        private suspend fun run(task: ClaimedTask): TaskResult =
            try {
                val payload = OpenApiJson.decodeFromJsonElement(definition.payloadSerializer, task.payload)
                val result = definition.handler(payload)
                TaskResult.Succeeded(OpenApiJson.encodeToJsonElement(definition.resultSerializer, result))
            } catch (e: Throwable) {
                // Cancelled by close: the task stays RUNNING and the next startup marks it interrupted. A handler
                // that throws a CancellationException of its own, such as a timeout, has failed like any other.
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                TaskResult.Failed(e.message ?: e.toString())
            }
    }

    private inner class Handle<R>(
        override val id: Long,
        private val definition: QueueDefinition<*, R>,
    ) : JobHandle<R> {
        override val progress: Flow<JobProgress> =
            flow {
                val live = board.watch(id)
                try {
                    // Watching before reading means no update committed after the snapshot can be missed, and a
                    // job pruned in the meantime still reaches its final state through the board
                    val snapshot = store.progress(id)
                    live.update { if (snapshot == null) it else newer(it, snapshot) }
                    if (live.value == null) return@flow
                    emitAll(
                        live.filterNotNull().transformWhile {
                            emit(it)
                            !it.status.isFinished
                        },
                    )
                } finally {
                    board.unwatch(id)
                }
            }

        override suspend fun results(): List<TaskOutcome<R>>? =
            store.tasks(id)?.map { task ->
                when (val result = task.result) {
                    null -> TaskOutcome.Pending(task.id)

                    is TaskResult.Succeeded -> TaskOutcome.Succeeded(
                        task.id,
                        OpenApiJson.decodeFromJsonElement(definition.resultSerializer, result.json),
                    )

                    is TaskResult.Failed -> TaskOutcome.Failed(task.id, result.error)
                }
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

// Updates of one job are published outside the write lock, so they can arrive out of order. A job only moves
// forward, through its status (declared in lifecycle order) and then through its finished task count.
private fun newer(
    current: JobProgress?,
    candidate: JobProgress,
): JobProgress {
    if (current == null) return candidate
    val forward = compareValuesBy(candidate, current, { it.status.ordinal }, { it.succeeded + it.failed })
    return if (forward > 0) candidate else current
}

/** Live progress of the jobs someone is collecting, so a job nobody watches costs nothing. */
private class ProgressBoard {
    private class Watch {
        val state = MutableStateFlow<JobProgress?>(null)
        var subscribers = 0
    }

    private val watches = ConcurrentHashMap<Long, Watch>()

    fun watch(jobId: Long): MutableStateFlow<JobProgress?> =
        watches.compute(jobId) { _, watch -> (watch ?: Watch()).apply { subscribers++ } }!!.state

    fun unwatch(jobId: Long) {
        watches.computeIfPresent(jobId) { _, watch -> watch.apply { subscribers-- }.takeIf { it.subscribers > 0 } }
    }

    fun publish(progress: JobProgress) {
        watches[progress.jobId]?.state?.update { newer(it, progress) }
    }
}
