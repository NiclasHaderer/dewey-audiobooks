package io.dewey.server.jobqueue

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.transformWhile
import java.util.concurrent.atomic.AtomicReferenceArray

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

    /** One outcome per task, in submit order. */
    fun results(): List<TaskOutcome<R>> = List(job.tasks.size) { job.outcomes[it] }
}

internal class JobState<P, R>(
    val id: Long,
    val dedupKey: String?,
    val tasks: List<P>,
) {
    val outcomes = AtomicReferenceArray<TaskOutcome<R>>(Array(tasks.size) { TaskOutcome.Pending })
    val progress = MutableStateFlow(JobProgress(id, JobStatus.WAITING, tasks.size, succeeded = 0, failed = 0))
    var nextTask = 0
}
