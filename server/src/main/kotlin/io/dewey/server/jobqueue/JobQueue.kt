package io.dewey.server.jobqueue

import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

internal const val FINISHED_RUNS_KEPT = 50

private val log = logger {}

// Messages tend to name the file that failed, like "Could not read /a/long/path.mp3", which the subject already says.
// Only the path as a whole, so "/a/b.mp3" leaves "/a/b.mp3.part" alone.
internal fun taskError(
    subject: JobSubject?,
    error: Throwable,
): TaskError {
    val path = (subject as? JobSubject.File)?.path
    val message =
        if (path == null) {
            error.message.orEmpty()
        } else {
            Regex("""(?<![\w./])(['"]?)${Regex.escape(path)}\1(?![\w./])""")
                .replace(error.message.orEmpty(), "")
                .trim()
                .removeSuffix(":")
                .trim()
        }
    return TaskError(subject, message.ifEmpty { null } ?: error::class.simpleName ?: "Unknown error")
}

private class RunningJob(
    val id: Long,
) : AbstractCoroutineContextElement(RunningJob) {
    companion object Key : CoroutineContext.Key<RunningJob>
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
     * Every job not yet finished and the last [FINISHED_RUNS_KEPT] finished runs of each type, then, at most every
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

    private fun jobs(): List<JobSummary> = synchronized(tracking) { finished + unfinished.values.map { it.summary() } }

    // Counted per type, so a stream of file changes cannot push the last scan out, and a run goes with its parts, so
    // no part outlives the run it belongs to
    private fun forgetOldRuns(type: JobType) {
        val runs = finished.filter { it.type == type && it.parentId == null }
        if (runs.size <= FINISHED_RUNS_KEPT) return
        val oldest = runs.first().progress.jobId
        finished.removeAll { it.progress.jobId == oldest || it.parentId == oldest }
    }

    fun <P, R> submit(
        type: JobType,
        queue: Queue<P, R>,
        tasks: List<P>,
        subject: JobSubject? = null,
        dedupKey: String? = null,
    ): JobHandle<R> = JobHandle(lane(queue).create(tasks, type, subject, parentId = null, dedupKey, completed = true))

    /** Opened while a task of another job runs, the job is part of that one. */
    suspend fun <P, R> open(
        type: JobType,
        queue: Queue<P, R>,
        subject: JobSubject? = null,
    ): OpenJob<P, R> {
        val parentId = currentCoroutineContext()[RunningJob]?.id
        val lane = lane(queue)
        return OpenJob(lane, lane.create(emptyList(), type, subject, parentId, dedupKey = null, completed = false))
    }

    fun <P : Any> batching(
        type: JobType,
        queue: Queue<P, *>,
        merge: MutableSet<P>.(P) -> Unit = { add(it) },
    ): SendChannel<P> = batching(type, queue, { it }, merge)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T : Any, P> batching(
        type: JobType,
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
                val job = submit(type, queue, batch.map(toTask))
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
            type: JobType,
            subject: JobSubject?,
            parentId: Long?,
            dedupKey: String?,
            completed: Boolean,
        ): JobState<P, R> =
            synchronized(lock) {
                // Only waiting jobs: a running one may already be past whatever a new request asks for
                dedupKey?.let { key -> waiting.firstOrNull { it.dedupKey == key } }?.let { return it }
                val job = JobState<P, R>(ids.incrementAndGet(), queue.name, type, subject, parentId, dedupKey)
                tasks.forEach { enqueue(job, it) }
                job.completed = completed
                synchronized(tracking) { unfinished[job.id] = job }
                when {
                    job.isDone -> finish(job)
                    active == null -> activate(job)
                    else -> waiting += job
                }
                changed()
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
            changed()
            if (active === job) wake.trySend(Unit)
        }

        fun complete(job: JobState<P, R>) {
            synchronized(lock) {
                if (job.completed) return
                job.completed = true
                if (job.isDone) finish(job)
                changed()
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
                complete(job, index, task, withContext(RunningJob(job.id)) { run(task) })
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
            task: P,
            outcome: TaskOutcome<R>,
        ) = synchronized(lock) {
            job.outcomes[index] = outcome
            job.progress.update {
                when (outcome) {
                    is TaskOutcome.Succeeded -> it.copy(succeeded = it.succeeded + 1)
                    else -> it.copy(failed = it.failed + 1)
                }
            }
            if (outcome is TaskOutcome.Failed && job.errors.size < TASK_ERRORS_KEPT) {
                job.errors += taskError(queue.subject(task), outcome.error)
            }
            if (job.isDone) finish(job)
            changed()
        }

        private fun activate(job: JobState<P, R>) {
            active = job
            job.startedAt = Clock.System.now()
            job.progress.update { it.copy(status = JobStatus.ACTIVE) }
            wake.trySend(Unit)
        }

        private fun logFinished(
            job: JobState<P, R>,
            progress: JobProgress,
            finishedAt: Instant,
        ) {
            val took = job.startedAt?.let { finishedAt - it } ?: Duration.ZERO
            val what = listOfNotNull(job.type.name.lowercase(), job.subject).joinToString(" of ")
            val counts = "${progress.succeeded} succeeded, ${progress.failed} failed"
            if (progress.failed == 0) {
                log.info { "Job ${job.id} ($what) finished in $took: $counts" }
            } else {
                log.warn { "Job ${job.id} ($what) finished in $took: $counts, first: ${job.errors.firstOrNull()}" }
            }
        }

        private fun finish(job: JobState<P, R>) {
            val finishedAt = Clock.System.now()
            job.finishedAt = finishedAt
            val progress =
                job.progress.value.let {
                    it.copy(status = if (it.failed == 0) JobStatus.SUCCEEDED else JobStatus.COMPLETED_WITH_FAILURES)
                }
            // Into the history before the job reads as finished, so whoever saw it finish also finds it there
            synchronized(tracking) {
                unfinished -= job.id
                finished += job.summary().copy(progress = progress)
                forgetOldRuns(job.type)
            }
            job.progress.value = progress
            logFinished(job, progress, finishedAt)
            if (active === job) {
                active = null
                waiting.removeFirstOrNull()?.let(::activate)
            } else {
                waiting -= job
            }
        }
    }
}
