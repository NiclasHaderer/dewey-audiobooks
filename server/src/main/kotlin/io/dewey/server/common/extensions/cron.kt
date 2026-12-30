package io.dewey.server.common.extensions

import com.cronutils.model.CronType
import com.cronutils.model.definition.CronDefinitionBuilder
import com.cronutils.model.time.ExecutionTime
import com.cronutils.parser.CronParser
import java.time.ZoneId
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant

private val parser = CronParser(CronDefinitionBuilder.instanceDefinitionFor(CronType.UNIX))

/** Null if [cron] is no cron expression or can never run, e.g. "0 0 30 2 *". 30th of February */
fun nextCronRun(
    cron: String,
    after: Instant,
): Instant? {
    val parsed =
        try {
            parser.parse(cron)
        } catch (_: IllegalArgumentException) {
            return null
        }
    return ExecutionTime
        .forCron(parsed)
        .nextExecution(after.toJavaInstant().atZone(ZoneId.systemDefault()))
        .getOrNull()
        ?.toInstant()
        ?.toKotlinInstant()
}
