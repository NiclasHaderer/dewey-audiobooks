package io.dewey.server.jobqueue

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.transformWhile
import java.util.Collections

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

    /** One outcome per task, in the order they were added. */
    fun results(): List<TaskOutcome<R>> = synchronized(job.outcomes) { job.outcomes.toList() }
}

/** A job that takes tasks until [complete] is called, and only finishes after that. */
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
    val dedupKey: String?,
) {
    // Tasks leave this once claimed, so a job that is fed while it runs only holds the ones not yet started
    val pending = ArrayDeque<P>()
    val outcomes: MutableList<TaskOutcome<R>> = Collections.synchronizedList(ArrayList())
    val progress = MutableStateFlow(JobProgress(id, JobStatus.WAITING, total = 0, succeeded = 0, failed = 0))
    var claimed = 0
    var completed = false

    val isDone get() = completed && progress.value.tasksDone
}
