package io.dewey.server.jobqueue

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException

class JobQueue(
    private val scope: CoroutineScope,
) {
    private val ids = AtomicLong()
    private val lanes = ConcurrentHashMap<Queue<*, *>, Lane<*, *>>()

    fun stop() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

    fun <P, R> submit(
        queue: Queue<P, R>,
        tasks: List<P>,
        dedupKey: String? = null,
    ): JobHandle<R> = JobHandle(lane(queue).submit(tasks, dedupKey))

    fun <T : Any, P> batching(
        queue: Queue<P, *>,
        toTask: (T) -> P,
        merge: MutableSet<T>.(T) -> Unit = { add(it) },
    ): SendChannel<T> {
        val requests = Channel<T>(Channel.UNLIMITED)
        scope.launch {
            val batch = LinkedHashSet<T>()
            while (true) {
                batch.merge(requests.receive())
                while (true) batch.merge(requests.tryReceive().getOrNull() ?: break)
                val job = submit(queue, batch.map(toTask))
                batch.clear()
                job.progress.last()
            }
        }
        return requests
    }

    @Suppress("UNCHECKED_CAST")
    private fun <P, R> lane(queue: Queue<P, R>): Lane<P, R> =
        lanes.computeIfAbsent(queue) { Lane(queue).also { it.start() } } as Lane<P, R>

    private inner class Lane<P, R>(
        private val queue: Queue<P, R>,
    ) {
        private val lock = Any()
        private var active: JobState<P, R>? = null
        private val waiting = ArrayDeque<JobState<P, R>>()
        private val wake = Channel<Unit>(Channel.CONFLATED)

        fun start() = repeat(queue.concurrency) { scope.launch { work() } }

        fun submit(
            tasks: List<P>,
            dedupKey: String?,
        ): JobState<P, R> =
            synchronized(lock) {
                // Only waiting jobs: a running one may already be past whatever a new request asks for
                dedupKey?.let { key -> waiting.firstOrNull { it.dedupKey == key } }?.let { return it }
                val job = JobState<P, R>(ids.incrementAndGet(), dedupKey, tasks)
                when {
                    tasks.isEmpty() -> finish(job)
                    active == null -> activate(job)
                    else -> waiting += job
                }
                job
            }

        // A signal wakes one idle worker, which passes it on after each claim, so every idle worker wakes up as long
        // as there are tasks left to claim
        private suspend fun work() {
            while (true) {
                val (job, index) = claim() ?: run {
                    wake.receive()
                    continue
                }
                wake.trySend(Unit)
                complete(job, index, run(job.tasks[index]))
            }
        }

        private fun claim(): Pair<JobState<P, R>, Int>? =
            synchronized(lock) {
                val job = active?.takeIf { it.nextTask < it.tasks.size } ?: return null
                job to job.nextTask++
            }

        private suspend fun run(task: P): TaskOutcome<R> =
            try {
                TaskOutcome.Succeeded(queue.handler(task))
            } catch (e: Throwable) {
                // Cancelled with the scope, the task stays pending. A handler that throws a CancellationException of its
                // own, such as a timeout, has failed like any other.
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                TaskOutcome.Failed(e)
            }

        private fun complete(
            job: JobState<P, R>,
            index: Int,
            outcome: TaskOutcome<R>,
        ) = synchronized(lock) {
            job.outcomes[index] = outcome
            job.progress.update {
                when (outcome) {
                    is TaskOutcome.Succeeded -> it.copy(succeeded = it.succeeded + 1)
                    else -> it.copy(failed = it.failed + 1)
                }
            }
            val progress = job.progress.value
            if (progress.succeeded + progress.failed == progress.total) finish(job)
        }

        private fun activate(job: JobState<P, R>) {
            active = job
            job.progress.update { it.copy(status = JobStatus.ACTIVE) }
            wake.trySend(Unit)
        }

        private fun finish(job: JobState<P, R>) {
            job.progress.update {
                it.copy(status = if (it.failed == 0) JobStatus.SUCCEEDED else JobStatus.COMPLETED_WITH_FAILURES)
            }
            if (active === job) {
                active = null
                waiting.removeFirstOrNull()?.let(::activate)
            }
        }
    }
}
