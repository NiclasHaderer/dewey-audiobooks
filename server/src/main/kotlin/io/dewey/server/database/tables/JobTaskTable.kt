package io.dewey.server.database.tables

import io.dewey.server.database.extensions.json
import io.dewey.server.database.extensions.timestampMillis
import io.dewey.server.jobqueue.TaskStatus
import kotlinx.serialization.json.JsonElement
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq

object JobTaskTable : LongIdTable("job_task") {
    val job = reference("job_id", JobTable, onDelete = ReferenceOption.CASCADE).index()
    val status = enumerationByName<TaskStatus>("status", TaskStatus.entries.maxOf { it.name.length })
    val payload = json<JsonElement>("payload")
    val result = json<JsonElement>("result").nullable()
    val error = text("error").nullable()
    val startedAt = timestampMillis("started_at").nullable()
    val finishedAt = timestampMillis("finished_at").nullable()

    // Partial, so claiming stays cheap however many finished tasks are retained
    init {
        index("job_task_claimable", false, job, id) { status eq TaskStatus.PENDING }
        index("job_task_running", false, status) { status eq TaskStatus.RUNNING }
    }
}
