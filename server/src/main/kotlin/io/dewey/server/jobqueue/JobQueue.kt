package io.dewey.server.jobqueue

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException

class JobQueue(
    private val scope: CoroutineScope,
    queues: List<Queue<*, *>>,
) {
    private val ids = AtomicLong()
    private val lanes = queues.associateWith { Lane(it) }

    init {
        lanes.values.forEach { it.start() }
    }

    fun <P, R> submit(
        queue: Queue<P, R>,
        tasks: List<P>,
        dedupKey: String? = null,
    ): JobHandle<R> = JobHandle(lane(queue).submit(tasks, dedupKey))

    /** Null once the job has been pruned. */
    fun <R> getJob(
        queue: Queue<*, R>,
        jobId: Long,
    ): JobHandle<R>? = lane(queue).jobs[jobId]?.let(::JobHandle)

    @Suppress("UNCHECKED_CAST")
    private fun <P, R> lane(queue: Queue<P, R>): Lane<P, R> =
        requireNotNull(lanes[queue]) { "Queue ${queue.name} was not passed to this JobQueue" } as Lane<P, R>

    private inner class Lane<P, R>(
        private val queue: Queue<P, R>,
    ) {
        val jobs = ConcurrentHashMap<Long, JobState<P, R>>()
        private val lock = Any()
        private var active: JobState<P, R>? = null
        private val waiting = ArrayDeque<JobState<P, R>>()
        private val finished = ArrayDeque<JobState<P, R>>()
        private val unfinishedByKey = HashMap<String, JobState<P, R>>()
        private val wake = Channel<Unit>(Channel.CONFLATED)

        fun start() = repeat(queue.concurrency) { scope.launch { work() } }

        fun submit(
            tasks: List<P>,
            dedupKey: String?,
        ): JobState<P, R> =
            synchronized(lock) {
                dedupKey?.let(unfinishedByKey::get)?.let { return it }
                val job = JobState<P, R>(ids.incrementAndGet(), dedupKey, tasks)
                jobs[job.id] = job
                if (dedupKey != null) unfinishedByKey[dedupKey] = job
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
                val claimed = claim()
                if (claimed == null) {
                    wake.receive()
                    continue
                }
                wake.trySend(Unit)
                val (job, index) = claimed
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
            job.dedupKey?.let { unfinishedByKey.remove(it, job) }
            finished.addFirst(job)
            while (finished.size > queue.keepLast) jobs -= finished.removeLast().id
            if (active === job) {
                active = null
                waiting.removeFirstOrNull()?.let(::activate)
            }
        }
    }
}
