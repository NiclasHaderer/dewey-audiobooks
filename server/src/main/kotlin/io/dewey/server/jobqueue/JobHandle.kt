package io.dewey.server.jobqueue

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.transformWhile

class JobHandle<R> internal constructor(
    val id: Long,
    progress: StateFlow<JobProgress>,
    private val outcomes: List<TaskOutcome<R>>,
) {
    /** Completes once the job has finished. */
    val progress: Flow<JobProgress> =
        progress.transformWhile {
            emit(it)
            !it.status.isFinished
        }

    fun results(): List<TaskOutcome<R>> = synchronized(outcomes) { outcomes.toList() }
}

class OpenJob<P, R> internal constructor(
    val handle: JobHandle<R>,
    private val feed: (P) -> Unit,
    private val close: () -> Unit,
) {
    fun add(task: P) = feed(task)

    fun complete() = close()
}
