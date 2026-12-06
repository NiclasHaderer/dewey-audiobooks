package io.dewey.server.jobqueue

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.transformWhile
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Clock
import kotlin.time.Instant

class JobHandle<R> internal constructor(
    private val job: JobState<*, R>,
) {
    val id get() = job.id

    /** Completes once the job has finished. */
    val progress: Flow<JobProgress> =
        job.progress.transformWhile {
            emit(it)
            !it.status.isFinished
        }

    fun results(): List<TaskOutcome<R>> = synchronized(job.outcomes) { job.outcomes.toList() }
}

class OpenJob<P, R> internal constructor(
    private val lane: JobQueue.Lane<P, R>,
    private val job: JobState<P, R>,
) {
    val handle = JobHandle(job)

    fun add(task: P) = lane.add(job, task)

    fun complete() = lane.complete(job)
}

internal class JobState<P, R>(
    val id: Long,
    val queue: String,
    val type: JobType,
    val subject: JobSubject?,
    val parentId: Long?,
    val dedupKey: String?,
) {
    val createdAt = Clock.System.now()

    // Written under the lane's lock, but a summary of all jobs is taken without it, errors included
    @Volatile
    var startedAt: Instant? = null

    @Volatile
    var finishedAt: Instant? = null

    val errors = CopyOnWriteArrayList<TaskError>()

    // Tasks leave this once claimed, so a job that is fed while it runs only holds the ones not yet started
    val pending = ArrayDeque<P>()
    val outcomes: MutableList<TaskOutcome<R>> = Collections.synchronizedList(ArrayList())
    val progress = MutableStateFlow(JobProgress(id, JobStatus.WAITING, total = 0, succeeded = 0, failed = 0))
    var claimed = 0
    var completed = false

    val isDone get() = completed && progress.value.tasksDone

    fun summary() =
        JobSummary(queue, type, subject, parentId, progress.value, errors.toList(), createdAt, startedAt, finishedAt)
}
