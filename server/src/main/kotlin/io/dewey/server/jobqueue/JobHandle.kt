package io.dewey.server.jobqueue

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformWhile

class JobHandle<R> internal constructor(
    val id: Long,
    progress: StateFlow<JobProgress>,
    private val outcomes: List<TaskOutcome<R>>,
    private val workError: () -> Throwable?,
) {
    /** Completes once the job has finished. */
    val progress: Flow<JobProgress> =
        progress.transformWhile {
            emit(it)
            !it.status.isFinished
        }

    fun results(): List<TaskOutcome<R>> = synchronized(outcomes) { outcomes.toList() }

    /** What failed the work of a [JobQueue.run] job outside its tasks. */
    fun error(): Throwable? = workError()
}

class OpenJob<P> internal constructor(
    private val feed: (P) -> Unit,
    private val progress: StateFlow<JobProgress>,
) {
    fun add(task: P) = feed(task)

    /** Suspends until every task added so far has run. */
    suspend fun awaitTasks() {
        progress.first { it.tasksDone }
    }
}
