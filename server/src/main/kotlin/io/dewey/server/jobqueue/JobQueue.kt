package io.dewey.server.jobqueue

import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.CoroutineScope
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

internal const val FINISHED_RUNS_KEPT = 50

private val log = logger {}

// Messages tend to name the file that failed, like "Could not read /a/long/path.mp3", which the subject already says.
// Only the path as a whole, so "/a/b.mp3" leaves "/a/b.mp3.part" alone.
internal fun taskError(
    subject: TaskSubject?,
    error: Throwable,
): TaskError {
    val path = (subject as? TaskSubject.File)?.path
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

private class JobState<P, R>(
    val id: Long,
    val kind: JobKind,
) {
    val createdAt = Clock.System.now()

    // Written under the lane's lock, but a summary of all jobs is taken without it, errors included
    @Volatile
    var startedAt: Instant? = null

    @Volatile
    var finishedAt: Instant? = null

    val errors = CopyOnWriteArrayList<TaskError>()

    @Volatile
    var workError: Throwable? = null

    // Tasks leave this once claimed, so a job that is fed while it runs only holds the ones not yet started
    val pending = ArrayDeque<P>()
    val outcomes: MutableList<TaskOutcome<R>> = Collections.synchronizedList(ArrayList())
    val progress = MutableStateFlow(JobProgress(id, JobStatus.WAITING, total = 0, succeeded = 0, failed = 0))
    var claimed = 0
    var completed = false

    val isDone get() = completed && progress.value.tasksDone

    val handle get() = JobHandle(id, progress, outcomes) { workError }

    fun summary() = JobSummary(kind, progress.value, errors.toList(), createdAt, startedAt, finishedAt)
}

class JobQueue(
    private val scope: CoroutineScope,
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

    private fun jobs(): List<JobSummary> = synchronized(tracking) { finished + unfinished.values.map { it.summary() } }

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
     * Runs [work] once the job is active, and the tasks it adds are the job's. The job finishes once [work] has
     * returned and its tasks have run. With [dedup], a waiting job that does the same work is returned instead, and
     * this [work] never runs.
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
                scope.launch {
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
                while (true) batch.merge(requests.tryReceive().getOrNull() ?: break)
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
                tasks.forEach { enqueue(job, it) }
                job.completed = completed
                synchronized(tracking) { unfinished[job.id] = job }
                when {
                    job.isDone -> finish(job)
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

        // First among the errors, since it says why the job stopped short rather than what one task could not do
        fun fail(
            job: JobState<P, R>,
            error: Throwable,
        ) = synchronized(lock) {
            job.workError = error
            job.errors.add(0, taskError(null, error))
            if (job.errors.size > TASK_ERRORS_KEPT) job.errors.removeAt(job.errors.lastIndex)
            changed()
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
                complete(job, index, task, run(task))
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
            val counts = "${progress.succeeded} succeeded, ${progress.failed} failed"
            if (progress.failed == 0) {
                log.info { "Job ${job.id} (${job.kind}) finished in $took: $counts" }
            } else {
                log.warn {
                    "Job ${job.id} (${job.kind}) finished in $took: $counts, first: ${job.errors.firstOrNull()}"
                }
            }
        }

        private fun finish(job: JobState<P, R>) {
            val finishedAt = Clock.System.now()
            job.finishedAt = finishedAt
            val progress =
                job.progress.value.let {
                    it.copy(
                        status = if (it.failed == 0 &&
                            job.workError == null
                        ) {
                            JobStatus.SUCCEEDED
                        } else {
                            JobStatus.COMPLETED_WITH_FAILURES
                        },
                    )
                }
            // Into the history before the job reads as finished, so whoever saw it finish also finds it there
            synchronized(tracking) {
                unfinished -= job.id
                finished += job.summary().copy(progress = progress)
                forgetOldRuns(job.kind)
            }
            job.progress.value = progress
            logFinished(job, progress, finishedAt)
            // Only the active job runs tasks or work, so only it can finish later than when it was created
            if (active === job) {
                active = null
                waiting.removeFirstOrNull()?.let(::activate)
            }
        }
    }
}
