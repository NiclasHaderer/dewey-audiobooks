package io.dewey.server.common.scheduling

import io.dewey.server.common.extensions.nextExecution
import java.time.Duration
import java.time.LocalDateTime

data class QueuedTask(
    val name: String,
    val executeAt: LocalDateTime,
)

sealed class ScheduledTask(
    val task: CronTask,
    val executeAt: LocalDateTime,
    val cause: String,
) {
    fun timeUntilExecution(): Duration = Duration.between(LocalDateTime.now(), executeAt)

    suspend fun run() = task.callback()
}

class ScheduledCronTask(
    task: CronTask,
) : ScheduledTask(task, task.cron.nextExecution(), task.cron.asString())

class ScheduledManualTask(
    task: CronTask,
) : ScheduledTask(task, LocalDateTime.now(), "Launched manually")
