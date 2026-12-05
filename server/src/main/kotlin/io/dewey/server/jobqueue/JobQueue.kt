package io.dewey.server.jobqueue

import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal const val FINISHED_RUNS_KEPT = 50

private val log = logger {}

private fun taskError(
    subject: TaskSubject?,
    error: Throwable,
) = TaskError(subject, error.message ?: error::class.simpleName ?: "Unknown error")

// Changed only under its lane's lock. Watchers and handles read it without the lock, through [summary] and the
// handle's outcomes.
private class JobState<P, R>(
    val id: Long,
    val kind: JobKind,
) {
    val summary =
        MutableStateFlow(
            JobSummary(kind, JobProgress(id, JobStatus.WAITING, 0, 0, 0), emptyList(), Clock.System.now(), null, null),
        )
    val progress = summary.map { it.progress }

    private val pending = ArrayDeque<IndexedValue<P>>()
    private val outcomes: MutableList<TaskOutcome<R>> = Collections.synchronizedList(ArrayList())

    @Volatile
    private var workError: Throwable? = null

    var completed = false
        private set

    val readyToFinish get() = summary.value.progress.let { completed && it.tasksDone && !it.status.isFinished }

    val handle get() = JobHandle(id, progress, outcomes) { workError }

    fun complete() {
        completed = true
    }

    fun add(task: P) {
        pending += IndexedValue(outcomes.size, task)
        outcomes += TaskOutcome.Pending
        summary.update { it.copy(progress = it.progress.copy(total = it.progress.total + 1)) }
    }

    fun claim() = pending.removeFirstOrNull()

    fun record(
        index: Int,
        outcome: TaskOutcome<R>,
        subject: TaskSubject?,
    ) {
        outcomes[index] = outcome
        val failure = (outcome as? TaskOutcome.Failed)?.let { taskError(subject, it.error) }
        summary.update {
            val progress =
                if (failure == null) {
                    it.progress.copy(succeeded = it.progress.succeeded + 1)
                } else {
                    it.progress.copy(failed = it.progress.failed + 1)
                }
            it.copy(progress = progress, errors = it.errors + listOfNotNull(failure))
        }
    }

    fun fail(error: Throwable) {
        workError = error
        summary.update { it.copy(errors = listOf(taskError(null, error)) + it.errors) }
    }

    fun start() =
        summary.update {
            it.copy(progress = it.progress.copy(status = JobStatus.ACTIVE), startedAt = Clock.System.now())
        }

    fun finished() =
        summary.value.let {
            val status = if (it.errors.isEmpty()) JobStatus.SUCCEEDED else JobStatus.COMPLETED_WITH_FAILURES
            it.copy(progress = it.progress.copy(status = status), finishedAt = Clock.System.now())
        }
}

/**
 * A batch is sent once no request came for [quiet], it holds [maxSize] requests, or its first request waited
 * [maxWait], whichever comes first.
 */
data class BatchLimits(
    val quiet: Duration = 1.seconds,
    val maxSize: Int = 1000,
    val maxWait: Duration = 10.seconds,
)

class JobQueue(
    private val scope: CoroutineScope,
    private val batches: BatchLimits = BatchLimits(),
) {
    private val ids = AtomicLong()
    private val lanes = ConcurrentHashMap<Queue<*, *>, Lane<*, *>>()

    private val tracking = Any()
    private val unfinished = LinkedHashMap<Long, JobState<*, *>>()
    private val finished = ArrayDeque<JobSummary>()

    // Bumped after every change instead of carrying it: a watcher that falls behind skips to the latest revision and
    // reads the jobs as they are then, so no job's last state can be lost, however many changes it missed
    private val revision = MutableStateFlow(0L)

    private fun changed() = revision.update { it + 1 }

    /**
     * Every job not yet finished and the last [FINISHED_RUNS_KEPT] finished runs of each kind, then, at most every
     * [interval], the jobs that changed and the ones no longer kept.
     */
    fun watch(interval: Duration): Flow<JobChanges> =
        flow {
            var sent: Map<Long, JobSummary>? = null
            revision.collect {
                val current = jobs().associateBy { it.progress.jobId }
                val changed = current.values.filter { job -> sent?.get(job.progress.jobId) != job }
                val removed = sent.orEmpty().keys - current.keys
                if (sent == null || changed.isNotEmpty() || removed.isNotEmpty()) {
                    emit(JobChanges(changed, removed.toList()))
                }
                sent = current
                delay(interval)
            }
        }

    private fun jobs(): List<JobSummary> =
        synchronized(tracking) { finished + unfinished.values.map { it.summary.value } }

    // Counted per kind, so a stream of file changes cannot push the last scan out
    private fun forgetOldRuns(kind: JobKind) {
        val runs = finished.filter { it.kind::class == kind::class }
        if (runs.size > FINISHED_RUNS_KEPT) finished -= runs.first()
    }

    fun <P, R> submit(
        kind: JobKind,
        queue: Queue<P, R>,
        tasks: List<P>,
    ): JobHandle<R> = lane(queue).create(tasks, kind, dedup = false, completed = true).handle

    /**
     * [work] starts once the job is active, and the job finishes once [work] has returned and its tasks have run. With
     * [dedup], a waiting job that does the same work is returned instead, and this [work] never runs.
     */
    fun <P, R> run(
        kind: JobKind,
        queue: Queue<P, R>,
        dedup: Boolean = false,
        work: suspend OpenJob<P>.() -> Unit,
    ): JobHandle<R> {
        val lane = lane(queue)
        return lane
            .create(emptyList(), kind, dedup, completed = false) { job ->
                // Atomic, so a scope cancelled before the work starts still reaches the finally that completes the job
                scope.launch(start = CoroutineStart.ATOMIC) {
                    try {
                        job.progress.first { it.status == JobStatus.ACTIVE }
                        OpenJob<P>({ lane.add(job, it) }, job.progress).work()
                    } catch (e: Throwable) {
                        // Cancelled with the scope, the work is not failed, only stopped
                        if (e is CancellationException) currentCoroutineContext().ensureActive()
                        lane.fail(job, e)
                    } finally {
                        lane.complete(job)
                    }
                }
            }.handle
    }

    fun <P : Any> batching(
        kind: JobKind,
        queue: Queue<P, *>,
        merge: MutableSet<P>.(P) -> Unit = { add(it) },
    ): SendChannel<P> = batching(kind, queue, { it }, merge)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T : Any, P> batching(
        kind: JobKind,
        queue: Queue<P, *>,
        toTask: (T) -> P,
        merge: MutableSet<T>.(T) -> Unit = { add(it) },
    ): SendChannel<T> {
        val requests = Channel<T>(Channel.UNLIMITED)
        scope.launch {
            val batch = LinkedHashSet<T>()
            while (true) {
                batch.merge(requests.receive())
                val deadline = TimeSource.Monotonic.markNow() + batches.maxWait
                while (batch.size < batches.maxSize) {
                    val wait = minOf(batches.quiet, -deadline.elapsedNow())
                    if (!wait.isPositive()) break
                    // A select, not withTimeoutOrNull around receive: a timeout that cancels a receive which already
                    // took a request drops that request
                    val next =
                        select<T?> {
                            requests.onReceive { it }
                            onTimeout(wait) { null }
                        }
                    batch.merge(next ?: break)
                }
                val job = submit(kind, queue, batch.map(toTask))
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

        fun create(
            tasks: List<P>,
            kind: JobKind,
            dedup: Boolean,
            completed: Boolean,
            onCreated: (JobState<P, R>) -> Unit = {},
        ): JobState<P, R> =
            synchronized(lock) {
                // Only waiting jobs: a running one may already be past whatever a new request asks for
                if (dedup) waiting.firstOrNull { it.kind.sameWorkAs(kind) }?.let { return it }
                val job = JobState<P, R>(ids.incrementAndGet(), kind)
                tasks.forEach(job::add)
                if (completed) job.complete()
                synchronized(tracking) { unfinished[job.id] = job }
                when {
                    job.readyToFinish -> finish(job)
                    active == null -> activate(job)
                    else -> waiting += job
                }
                changed()
                onCreated(job)
                job
            }

        fun add(
            job: JobState<P, R>,
            task: P,
        ) = change(job) {
            // Whoever feeds a job stops along with the queue, instead of filling one that will never run
            scope.ensureActive()
            check(!completed) { "Job $id of queue ${queue.name} is already complete" }
            add(task)
            if (active === job) wake.trySend(Unit)
        }

        fun complete(job: JobState<P, R>) = change(job) { complete() }

        fun fail(
            job: JobState<P, R>,
            error: Throwable,
        ) = change(job) { fail(error) }

        private fun change(
            job: JobState<P, R>,
            block: JobState<P, R>.() -> Unit,
        ) = synchronized(lock) {
            job.block()
            if (job.readyToFinish) finish(job)
            changed()
        }

        // A signal wakes one idle worker, which passes it on after each claim, so every idle worker wakes up as long
        // as there are tasks left to claim
        private suspend fun work() {
            while (true) {
                // Handlers that block never suspend, so a busy worker would otherwise miss the cancellation
                currentCoroutineContext().ensureActive()
                val (job, claimed) = claim() ?: run {
                    wake.receive()
                    continue
                }
                wake.trySend(Unit)
                val outcome = run(claimed.value)
                change(job) { record(claimed.index, outcome, queue.subject(claimed.value)) }
            }
        }

        private fun claim() = synchronized(lock) { active?.let { job -> job.claim()?.let { job to it } } }

        private suspend fun run(task: P): TaskOutcome<R> =
            try {
                TaskOutcome.Succeeded(queue.handler(task))
            } catch (e: Throwable) {
                // Cancelled with the scope, the task stays pending. A handler that throws a CancellationException of its
                // own, such as a timeout, has failed like any other.
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                TaskOutcome.Failed(e)
            }

        private fun activate(job: JobState<P, R>) {
            active = job
            job.start()
            wake.trySend(Unit)
        }

        private fun logFinished(job: JobSummary) {
            val took = job.startedAt?.let { job.finishedAt!! - it } ?: Duration.ZERO
            val counts = "${job.progress.succeeded} succeeded, ${job.progress.failed} failed"
            val name = "Job ${job.progress.jobId} (${job.kind})"
            if (job.progress.status == JobStatus.SUCCEEDED) {
                log.info { "$name finished in $took: $counts" }
            } else {
                log.warn { "$name finished in $took: $counts, first: ${job.errors.firstOrNull()}" }
            }
        }

        private fun finish(job: JobState<P, R>) {
            val done = job.finished()
            // Into the history before the job reads as finished, so whoever saw it finish also finds it there
            synchronized(tracking) {
                unfinished -= job.id
                finished += done
                forgetOldRuns(job.kind)
            }
            job.summary.value = done
            logFinished(done)
            if (active === job) {
                active = null
                waiting.removeFirstOrNull()?.let(::activate)
            }
        }
    }
}
