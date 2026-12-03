package io.dewey.server.jobqueue

import io.dewey.server.common.backgroundScope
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
    private val scope: CoroutineScope = backgroundScope(),
) {
    private val ids = AtomicLong()
    private val lanes = ConcurrentHashMap<Queue<*, *>, Lane<*, *>>()

    fun stop() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

    fun <P, R> submit(
        queue: Queue<P, R>,
        tasks: List<P>,
        dedupKey: String? = null,
    ): JobHandle<R> = JobHandle(lane(queue).create(tasks, dedupKey, completed = true))

    fun <P, R> open(queue: Queue<P, R>): OpenJob<P, R> =
        lane(queue).let { OpenJob(it, it.create(emptyList(), dedupKey = null, completed = false)) }

    fun <P : Any> batching(
        queue: Queue<P, *>,
        merge: MutableSet<P>.(P) -> Unit = { add(it) },
    ): SendChannel<P> = batching(queue, { it }, merge)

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

    internal inner class Lane<P, R>(
        private val queue: Queue<P, R>,
    ) {
        private val lock = Any()
        private var active: JobState<P, R>? = null
        private val waiting = ArrayDeque<JobState<P, R>>()
        private val wake = Channel<Unit>(Channel.CONFLATED)

        fun start() = repeat(queue.concurrency) { scope.launch { work() } }

        fun create(
            tasks: List<P>,
            dedupKey: String?,
            completed: Boolean,
        ): JobState<P, R> =
            synchronized(lock) {
                // Only waiting jobs: a running one may already be past whatever a new request asks for
                dedupKey?.let { key -> waiting.firstOrNull { it.dedupKey == key } }?.let { return it }
                val job = JobState<P, R>(ids.incrementAndGet(), dedupKey)
                tasks.forEach { enqueue(job, it) }
                job.completed = completed
                when {
                    job.isDone -> finish(job)
                    active == null -> activate(job)
                    else -> waiting += job
                }
                job
            }

        fun add(
            job: JobState<P, R>,
            task: P,
        ) = synchronized(lock) {
            // Whoever feeds a job stops along with the queue, instead of filling one that will never run
            scope.ensureActive()
            check(!job.completed) { "Job ${job.id} of queue ${queue.name} is already complete" }
            enqueue(job, task)
            if (active === job) wake.trySend(Unit)
        }

        fun complete(job: JobState<P, R>) {
            synchronized(lock) {
                if (job.completed) return
                job.completed = true
                if (job.isDone) finish(job)
            }
        }

        private fun enqueue(
            job: JobState<P, R>,
            task: P,
        ) {
            job.pending += task
            job.outcomes += TaskOutcome.Pending
            job.progress.update { it.copy(total = it.total + 1) }
        }

        // A signal wakes one idle worker, which passes it on after each claim, so every idle worker wakes up as long
        // as there are tasks left to claim
        private suspend fun work() {
            while (true) {
                // Handlers that block never suspend, so a busy worker would otherwise miss the cancellation
                currentCoroutineContext().ensureActive()
                val (job, index, task) = claim() ?: run {
                    wake.receive()
                    continue
                }
                wake.trySend(Unit)
                complete(job, index, run(task))
            }
        }

        private fun claim(): Triple<JobState<P, R>, Int, P>? =
            synchronized(lock) {
                val job = active ?: return null
                val task = job.pending.removeFirstOrNull() ?: return null
                Triple(job, job.claimed++, task)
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
            if (job.isDone) finish(job)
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
            } else {
                waiting -= job
            }
        }
    }
}
