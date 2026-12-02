package io.dewey.server.database.tables

import io.dewey.server.database.extensions.timestampMillis
import io.dewey.server.jobqueue.JobStatus
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull

// AUTOINCREMENT, so a pruned job's id is never handed out again and getJob cannot return a different job
object JobTable : LongIdTable("job") {
    val queue = text("queue")
    val dedupKey = text("dedup_key").nullable()
    val status = enumerationByName<JobStatus>("status", JobStatus.entries.maxOf { it.name.length })
    val total = integer("total")
    val succeeded = integer("succeeded").default(0)
    val failed = integer("failed").default(0)
    val createdAt = timestampMillis("created_at")
    val finishedAt = timestampMillis("finished_at").nullable()

    val UNFINISHED = JobStatus.entries.filterNot { it.isFinished }
    val FINISHED = JobStatus.entries.filter { it.isFinished }

    // The queue serializes its own writes, so these only fire on a logic bug, which then fails the write
    // instead of running two jobs of one queue at once
    init {
        uniqueIndex("job_one_active", queue) { status eq JobStatus.ACTIVE }
        uniqueIndex("job_dedup", queue, dedupKey) { (status inList UNFINISHED) and dedupKey.isNotNull() }
        index("job_waiting", false, queue, id) { status eq JobStatus.WAITING }
        index("job_retention", false, queue, finishedAt) { status inList FINISHED }
    }
}
