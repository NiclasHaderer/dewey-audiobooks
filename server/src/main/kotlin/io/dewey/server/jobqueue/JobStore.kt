package io.dewey.server.jobqueue

import io.dewey.server.database.tables.JobTable
import io.dewey.server.database.tables.JobTaskTable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.notInSubQuery
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock

internal data class ClaimedTask(
    val id: Long,
    val jobId: Long,
    val payload: JsonElement,
)

internal sealed interface TaskResult {
    val status: TaskStatus

    data class Succeeded(
        val json: JsonElement,
    ) : TaskResult {
        override val status get() = TaskStatus.SUCCEEDED
    }

    data class Failed(
        val error: String,
    ) : TaskResult {
        override val status get() = TaskStatus.FAILED
    }
}

/** [result] is null while the task has not finished. */
internal data class StoredTask(
    val id: Long,
    val result: TaskResult?,
)

private val INTERRUPTED = TaskResult.Failed("interrupted")

/** A finished job also hands its queue to the next waiting job, which is [promoted]. */
internal data class Transition(
    val progress: JobProgress,
    val promoted: JobProgress?,
)

internal class JobStore(
    private val keepLast: Map<String, Int>,
) {
    // Every queue write reads before it writes, so concurrent ones would only fail each other with SQLITE_BUSY
    private val writeLock = Mutex()

    private suspend fun <T> write(block: () -> T): T = writeLock.withLock { read(block) }

    private suspend fun <T> read(block: () -> T): T = withContext(Dispatchers.IO) { transaction { block() } }

    suspend fun submit(
        queue: String,
        dedupKey: String?,
        payloads: List<JsonElement>,
    ): JobProgress =
        write {
            if (dedupKey != null) {
                val existing =
                    JobTable
                        .selectAll()
                        .where {
                            (JobTable.queue eq queue) and (JobTable.dedupKey eq dedupKey) and
                                (JobTable.status inList JobTable.UNFINISHED)
                        }.singleOrNull()
                if (existing != null) return@write existing.toProgress()
            }

            val now = Clock.System.now()
            val status =
                when {
                    payloads.isEmpty() -> JobStatus.SUCCEEDED
                    activeJob(queue) != null -> JobStatus.WAITING
                    else -> JobStatus.ACTIVE
                }
            val jobId =
                JobTable.insertAndGetId {
                    it[JobTable.queue] = queue
                    it[JobTable.dedupKey] = dedupKey
                    it[JobTable.status] = status
                    it[total] = payloads.size
                    it[createdAt] = now
                    it[finishedAt] = now.takeIf { status == JobStatus.SUCCEEDED }
                }
            JobTaskTable.batchInsert(payloads, shouldReturnGeneratedValues = false) {
                this[JobTaskTable.job] = jobId
                this[JobTaskTable.status] = TaskStatus.PENDING
                this[JobTaskTable.payload] = it
            }
            if (status == JobStatus.SUCCEEDED) prune(queue)
            JobProgress(jobId.value, status, payloads.size, 0, 0)
        }

    suspend fun claim(
        queue: String,
        limit: Int,
    ): List<ClaimedTask> =
        write {
            val jobId = activeJob(queue) ?: return@write emptyList()
            val claimed =
                JobTaskTable
                    .select(JobTaskTable.id, JobTaskTable.payload)
                    .where { (JobTaskTable.job eq jobId) and (JobTaskTable.status eq TaskStatus.PENDING) }
                    .orderBy(JobTaskTable.id)
                    .limit(limit)
                    .map { ClaimedTask(it[JobTaskTable.id].value, jobId, it[JobTaskTable.payload]) }
            if (claimed.isNotEmpty()) {
                JobTaskTable.update({ JobTaskTable.id inList claimed.map { it.id } }) {
                    it[status] = TaskStatus.RUNNING
                    it[startedAt] = Clock.System.now()
                }
            }
            claimed
        }

    suspend fun complete(
        task: ClaimedTask,
        result: TaskResult,
    ): Transition =
        write {
            finishTasks(result) { JobTaskTable.id eq task.id }
            recordOutcomes(task.jobId, result, count = 1)
        }

    /** Must run before any queue claims, since it fails every task that is running. */
    fun recoverInterrupted() =
        transaction {
            val interrupted =
                JobTaskTable
                    .select(JobTaskTable.job)
                    .where { JobTaskTable.status eq TaskStatus.RUNNING }
                    .map { it[JobTaskTable.job].value }
            finishTasks(INTERRUPTED) { JobTaskTable.status eq TaskStatus.RUNNING }
            interrupted.groupingBy { it }.eachCount().forEach { (jobId, count) ->
                recordOutcomes(jobId, INTERRUPTED, count)
            }
        }

    suspend fun progress(jobId: Long): JobProgress? =
        read {
            JobTable
                .selectAll()
                .where { JobTable.id eq jobId }
                .singleOrNull()
                ?.toProgress()
        }

    suspend fun queueOf(jobId: Long): String? =
        read {
            JobTable
                .select(JobTable.queue)
                .where { JobTable.id eq jobId }
                .singleOrNull()
                ?.get(JobTable.queue)
        }

    /** Null once the job has been pruned, which an empty list could not tell apart from a job without tasks. */
    suspend fun tasks(jobId: Long): List<StoredTask>? =
        read {
            if (JobTable.select(JobTable.id).where { JobTable.id eq jobId }.empty()) return@read null
            JobTaskTable
                .selectAll()
                .where { JobTaskTable.job eq jobId }
                .orderBy(JobTaskTable.id)
                .map {
                    val result =
                        when (it[JobTaskTable.status]) {
                            TaskStatus.PENDING, TaskStatus.RUNNING -> null
                            TaskStatus.SUCCEEDED -> TaskResult.Succeeded(checkNotNull(it[JobTaskTable.result]))
                            TaskStatus.FAILED -> TaskResult.Failed(checkNotNull(it[JobTaskTable.error]))
                        }
                    StoredTask(it[JobTaskTable.id].value, result)
                }
        }

    private fun activeJob(queue: String): Long? =
        JobTable
            .select(JobTable.id)
            .where { (JobTable.queue eq queue) and (JobTable.status eq JobStatus.ACTIVE) }
            .singleOrNull()
            ?.get(JobTable.id)
            ?.value

    private fun finishTasks(
        result: TaskResult,
        where: () -> Op<Boolean>,
    ) {
        JobTaskTable.update(where) {
            it[status] = result.status
            when (result) {
                is TaskResult.Succeeded -> it[JobTaskTable.result] = result.json
                is TaskResult.Failed -> it[error] = result.error
            }
            it[finishedAt] = Clock.System.now()
        }
    }

    private fun recordOutcomes(
        jobId: Long,
        result: TaskResult,
        count: Int,
    ): Transition {
        val counter =
            when (result) {
                is TaskResult.Succeeded -> JobTable.succeeded
                is TaskResult.Failed -> JobTable.failed
            }
        JobTable.update({ JobTable.id eq jobId }) { it[counter] = counter + count }
        val job = JobTable.selectAll().where { JobTable.id eq jobId }.single()
        val progress = job.toProgress()
        if (progress.succeeded + progress.failed < progress.total) return Transition(progress, promoted = null)

        val status = if (progress.failed == 0) JobStatus.SUCCEEDED else JobStatus.COMPLETED_WITH_FAILURES
        JobTable.update({ JobTable.id eq jobId }) {
            it[JobTable.status] = status
            it[finishedAt] = Clock.System.now()
        }
        val queue = job[JobTable.queue]
        val promoted = promote(queue)
        prune(queue)
        return Transition(progress.copy(status = status), promoted)
    }

    private fun promote(queue: String): JobProgress? {
        val next =
            JobTable
                .selectAll()
                .where { (JobTable.queue eq queue) and (JobTable.status eq JobStatus.WAITING) }
                .orderBy(JobTable.id)
                .limit(1)
                .singleOrNull() ?: return null
        JobTable.update({ JobTable.id eq next[JobTable.id] }) { it[status] = JobStatus.ACTIVE }
        return next.toProgress().copy(status = JobStatus.ACTIVE)
    }

    // A queue that is no longer declared has no limit, so its finished jobs stay until it is declared again
    private fun prune(queue: String) {
        val keep = keepLast[queue] ?: return
        val finishedInQueue = (JobTable.queue eq queue) and (JobTable.status inList JobTable.FINISHED)
        val kept =
            JobTable
                .select(JobTable.id)
                .where { finishedInQueue }
                .orderBy(JobTable.finishedAt to SortOrder.DESC, JobTable.id to SortOrder.DESC)
                .limit(keep)
        JobTable.deleteWhere { finishedInQueue and (JobTable.id notInSubQuery kept) }
    }

    private fun ResultRow.toProgress() =
        JobProgress(
            jobId = this[JobTable.id].value,
            status = this[JobTable.status],
            total = this[JobTable.total],
            succeeded = this[JobTable.succeeded],
            failed = this[JobTable.failed],
        )
}
