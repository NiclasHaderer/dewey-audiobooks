package io.dewey.server.jobqueue

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

enum class JobStatus {
    WAITING,
    ACTIVE,
    SUCCEEDED,
    COMPLETED_WITH_FAILURES,
    ;

    val isFinished get() = this == SUCCEEDED || this == COMPLETED_WITH_FAILURES
}

enum class TaskStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    FAILED,
}

data class JobProgress(
    val jobId: Long,
    val status: JobStatus,
    val total: Int,
    val succeeded: Int,
    val failed: Int,
)

sealed interface TaskOutcome<out R> {
    val taskId: Long

    data class Succeeded<R>(
        override val taskId: Long,
        val result: R,
    ) : TaskOutcome<R>

    data class Failed(
        override val taskId: Long,
        val error: String,
    ) : TaskOutcome<Nothing>

    data class Pending(
        override val taskId: Long,
    ) : TaskOutcome<Nothing>
}

interface JobHandle<R> {
    val id: Long

    /**
     * The job's counters from the database, then live updates; completes once the job has finished. Completes
     * without emitting when the job was pruned before collection started.
     */
    val progress: Flow<JobProgress>

    /** One outcome per task, in submit order; null once the job has been pruned. */
    suspend fun results(): List<TaskOutcome<R>>?
}

interface JobQueue : AutoCloseable {
    /** The tasks must be of the payload type [queue] was declared with. */
    suspend fun <P, R> submit(
        queue: String,
        tasks: List<P>,
        dedupKey: String? = null,
    ): JobHandle<R>

    /** Null once the job has been pruned; [R] must be the result type of the job's queue. */
    suspend fun <R> getJob(jobId: Long): JobHandle<R>?

    companion object {
        /**
         * Runs on the default Exposed database, which must already be migrated. Recovers the tasks the previous
         * process left running before any queue starts, so this blocks on the database. Handlers run in [scope]
         * until [close].
         */
        fun open(
            scope: CoroutineScope,
            configure: JobQueueBuilder.() -> Unit,
        ): JobQueue = DatabaseJobQueue(scope, JobQueueBuilder().apply(configure).queues)
    }
}

class JobQueueBuilder internal constructor() {
    internal val queues = mutableListOf<QueueDefinition<*, *>>()

    inline fun <reified P, reified R> queue(
        name: String,
        concurrency: Int,
        keepLast: Int,
        noinline handler: suspend (P) -> R,
    ) = queue(name, concurrency, keepLast, serializer<P>(), serializer<R>(), handler)

    fun <P, R> queue(
        name: String,
        concurrency: Int,
        keepLast: Int,
        payloadSerializer: KSerializer<P>,
        resultSerializer: KSerializer<R>,
        handler: suspend (P) -> R,
    ) {
        require(concurrency >= 1) { "Queue $name needs a concurrency of at least 1, got $concurrency" }
        require(keepLast >= 0) { "Queue $name cannot keep a negative number of finished jobs, got $keepLast" }
        require(queues.none { it.name == name }) { "Queue $name is declared twice" }
        queues += QueueDefinition(name, concurrency, keepLast, payloadSerializer, resultSerializer, handler)
    }
}

internal class QueueDefinition<P, R>(
    val name: String,
    val concurrency: Int,
    val keepLast: Int,
    val payloadSerializer: KSerializer<P>,
    val resultSerializer: KSerializer<R>,
    val handler: suspend (P) -> R,
)
