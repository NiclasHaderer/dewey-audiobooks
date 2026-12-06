package io.dewey.server.jobqueue

import io.dewey.openapi.ktor.Description
import io.dewey.server.schedules.MatchableEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
enum class JobStatus {
    WAITING,
    ACTIVE,
    SUCCEEDED,
    COMPLETED_WITH_FAILURES,
    ;

    val isFinished get() = this == SUCCEEDED || this == COMPLETED_WITH_FAILURES
}

@Serializable
data class JobProgress(
    val jobId: Long,
    val status: JobStatus,
    val total: Int,
    val succeeded: Int,
    val failed: Int,
) {
    /** Every task added so far has run. An open job can still get more. */
    val tasksDone get() = succeeded + failed == total
}

@Serializable
enum class JobType {
    SCAN,
    REANALYZE,
    AUTO_MATCH,
    FILE_CHANGES,
}

@Serializable
sealed interface JobSubject {
    @Serializable
    @SerialName("library")
    data class Library(
        val libraryId: Uuid,
    ) : JobSubject

    @Serializable
    @SerialName("file")
    data class File(
        @Description("The library the file belongs to, unknown for a file change until it is handled")
        val libraryId: Uuid?,
        val path: String,
    ) : JobSubject

    @Serializable
    @SerialName("item")
    data class Item(
        val libraryId: Uuid,
        val entity: MatchableEntity,
        val id: Uuid,
    ) : JobSubject
}

@Serializable
data class JobSummary(
    val queue: String,
    val type: JobType,
    @Description("What this run was for, like the library it scanned")
    val subject: JobSubject?,
    @Description("The job this one does part of the work for, like the file imports of a scan")
    val parentId: Long?,
    val progress: JobProgress,
    @Description("The first failures of the job, at most $TASK_ERRORS_KEPT")
    val errors: List<TaskError>,
    val createdAt: Instant,
    val startedAt: Instant?,
    val finishedAt: Instant?,
)

@Serializable
data class JobChanges(
    val changed: List<JobSummary>,
    @Description("Jobs that dropped out of the kept history")
    val removed: List<Long>,
)

// A job can fail on every one of thousands of files, and the first few say what went wrong as well as all of them
internal const val TASK_ERRORS_KEPT = 5

@Serializable
data class TaskError(
    @Description("What the task worked on, like the file it imported, or nothing when its job already says")
    val subject: JobSubject?,
    val message: String,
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

/**
 * Jobs of one queue run one at a time; [handler] runs on up to [concurrency] of the active job's tasks at once.
 * [subject] says what a failed task worked on, so the errors of its job say what failed.
 */
class Queue<P, R>(
    val name: String,
    val concurrency: Int,
    internal val subject: (P) -> JobSubject? = { null },
    internal val handler: suspend (P) -> R,
) {
    init {
        require(concurrency >= 1) { "Queue $name needs a concurrency of at least 1, got $concurrency" }
    }
}
