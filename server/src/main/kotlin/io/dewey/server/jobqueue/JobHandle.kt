package io.dewey.server.jobqueue

import io.dewey.openapi.serializion.kotlin.OpenApiJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.serialization.KSerializer
import java.util.concurrent.ConcurrentHashMap

class JobHandle<R> internal constructor(
    val id: Long,
    private val resultSerializer: KSerializer<R>,
    private val store: JobStore,
    private val board: ProgressBoard,
) {
    /**
     * The job's counters from the database, then live updates; completes once the job has finished. Completes
     * without emitting when the job was pruned before collection started.
     */
    val progress: Flow<JobProgress> =
        flow {
            val live = board.watch(id)
            try {
                // Watching before reading means no update committed after the snapshot can be missed, and a job
                // pruned in the meantime still reaches its final state through the board
                val snapshot = store.progress(id)
                live.update { if (snapshot == null) it else newer(it, snapshot) }
                if (live.value == null) return@flow
                emitAll(
                    live.filterNotNull().transformWhile {
                        emit(it)
                        !it.status.isFinished
                    },
                )
            } finally {
                board.unwatch(id)
            }
        }

    /** One outcome per task, in submit order; null once the job has been pruned. */
    suspend fun results(): List<TaskOutcome<R>>? =
        store.tasks(id)?.map { task ->
            when (val result = task.result) {
                null -> TaskOutcome.Pending(task.id)

                is TaskResult.Succeeded -> TaskOutcome.Succeeded(
                    task.id,
                    OpenApiJson.decodeFromJsonElement(resultSerializer, result.json),
                )

                is TaskResult.Failed -> TaskOutcome.Failed(task.id, result.error)
            }
        }
}

// Updates of one job are published outside the write lock, so they can arrive out of order. A job only moves
// forward, through its status (declared in lifecycle order) and then through its finished task count.
private fun newer(
    current: JobProgress?,
    candidate: JobProgress,
): JobProgress {
    if (current == null) return candidate
    val forward = compareValuesBy(candidate, current, { it.status.ordinal }, { it.succeeded + it.failed })
    return if (forward > 0) candidate else current
}

/** Live progress of the jobs someone is collecting, so a job nobody watches costs nothing. */
internal class ProgressBoard {
    private class Watch {
        val state = MutableStateFlow<JobProgress?>(null)
        var subscribers = 0
    }

    private val watches = ConcurrentHashMap<Long, Watch>()

    fun watch(jobId: Long): MutableStateFlow<JobProgress?> =
        watches.compute(jobId) { _, watch -> (watch ?: Watch()).apply { subscribers++ } }!!.state

    fun unwatch(jobId: Long) {
        watches.computeIfPresent(jobId) { _, watch -> watch.apply { subscribers-- }.takeIf { it.subscribers > 0 } }
    }

    fun publish(progress: JobProgress) {
        watches[progress.jobId]?.state?.update { newer(it, progress) }
    }
}
