package io.dewey.server.common.scheduling

import com.cronutils.model.Cron

class CronTask(
    val name: String,
    val cron: Cron,
    val callback: suspend () -> Unit,
)
