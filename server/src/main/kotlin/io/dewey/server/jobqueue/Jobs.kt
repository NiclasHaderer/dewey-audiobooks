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
enum class ScanReason {
    REQUESTED,
    STARTUP,
    SCHEDULE,
    LIBRARY_CHANGED,
    MISSED_FILE_CHANGES,
}

const val REMATCH =
    "Match books, authors and series again even if they already have a match. Fields you edited stay as they are."

@Serializable
sealed interface JobKind {
    @Serializable
    @SerialName("scan")
    data class Scan(
        val libraryId: Uuid,
        @Description("Every file is read again, not only new and changed ones")
        val reanalyze: Boolean,
        val reason: ScanReason,
    ) : JobKind

    @Serializable
    @SerialName("file-changes")
    data object FileChanges : JobKind

    @Serializable
    @SerialName("auto-match")
    data class AutoMatch(
        @Description("The library whose items are matched, or null to match items across all libraries")
        val libraryId: Uuid?,
        @Description(REMATCH)
        val rematch: Boolean,
    ) : JobKind

    fun sameWorkAs(other: JobKind) =
        when (this) {
            is Scan -> other is Scan && other.libraryId == libraryId && other.reanalyze == reanalyze
            else -> this == other
        }
}

@Serializable
sealed interface TaskSubject {
    @Serializable
    @SerialName("file")
    data class File(
        @Description("The library the file belongs to, unknown for a file change until it is handled")
        val libraryId: Uuid?,
        val path: String,
    ) : TaskSubject

    @Serializable
    @SerialName("item")
    data class Item(
        val libraryId: Uuid,
        val entity: MatchableEntity,
        val id: Uuid,
    ) : TaskSubject
}

@Serializable
data class JobSummary(
    val kind: JobKind,
    val progress: JobProgress,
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

@Serializable
data class TaskError(
    @Description("What the task worked on, like the file it imported, or nothing when its job already says")
    val subject: TaskSubject?,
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

/** Jobs of one queue run one at a time; [handler] runs on up to [concurrency] of the active job's tasks at once. */
class Queue<P, R>(
    val name: String,
    val concurrency: Int,
    internal val subject: (P) -> TaskSubject? = { null },
    internal val handler: suspend (P) -> R,
) {
    init {
        require(concurrency >= 1) { "Queue $name needs a concurrency of at least 1, got $concurrency" }
    }
}
