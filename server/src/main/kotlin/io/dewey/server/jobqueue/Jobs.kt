package io.dewey.server.jobqueue

enum class JobStatus {
    WAITING,
    ACTIVE,
    SUCCEEDED,
    COMPLETED_WITH_FAILURES,
    ;

    val isFinished get() = this == SUCCEEDED || this == COMPLETED_WITH_FAILURES
}

data class JobProgress(
    val jobId: Long,
    val status: JobStatus,
    val total: Int,
    val succeeded: Int,
    val failed: Int,
)

sealed interface TaskOutcome<out R> {
    data class Succeeded<R>(
        val result: R,
    ) : TaskOutcome<R>

    data class Failed(
        val error: Throwable,
    ) : TaskOutcome<Nothing>

    data object Pending : TaskOutcome<Nothing>
}

/** Jobs of one queue run one at a time; [handler] runs on up to [concurrency] of the active job's tasks at once. */
class Queue<P, R>(
    val name: String,
    val concurrency: Int,
    val keepLast: Int,
    internal val handler: suspend (P) -> R,
) {
    init {
        require(concurrency >= 1) { "Queue $name needs a concurrency of at least 1, got $concurrency" }
        require(keepLast >= 0) { "Queue $name cannot keep a negative number of finished jobs, got $keepLast" }
    }
}
