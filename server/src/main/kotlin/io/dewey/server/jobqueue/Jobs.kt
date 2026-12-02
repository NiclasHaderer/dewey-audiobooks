package io.dewey.server.jobqueue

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

/** Jobs of one queue run one at a time; [handler] runs on up to [concurrency] of the active job's tasks at once. */
class Queue<P, R>
    @PublishedApi
    internal constructor(
        val name: String,
        val concurrency: Int,
        val keepLast: Int,
        internal val payloadSerializer: KSerializer<P>,
        internal val resultSerializer: KSerializer<R>,
        internal val handler: suspend (P) -> R,
    ) {
        init {
            require(concurrency >= 1) { "Queue $name needs a concurrency of at least 1, got $concurrency" }
            require(keepLast >= 0) { "Queue $name cannot keep a negative number of finished jobs, got $keepLast" }
        }
    }

inline fun <reified P, reified R> queue(
    name: String,
    concurrency: Int,
    keepLast: Int,
    noinline handler: suspend (P) -> R,
) = Queue(name, concurrency, keepLast, serializer<P>(), serializer<R>(), handler)
