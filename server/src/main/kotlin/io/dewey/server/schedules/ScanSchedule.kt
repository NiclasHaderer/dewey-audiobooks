package io.dewey.server.schedules

import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.common.extensions.nextCronRun
import io.dewey.server.database.tables.ServerSettingsTable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** When all libraries are scanned. Without a cron they never are on a schedule. */
class ScanSchedule(
    private val clock: Clock = Clock.System,
) {
    private val current by lazy {
        MutableStateFlow(
            transaction {
                ServerSettingsTable.select(ServerSettingsTable.scanCron).single()[ServerSettingsTable.scanCron]
            },
        )
    }

    val cron: String? get() = current.value

    fun nextRun(cron: String): Instant? = nextCronRun(cron, clock.now())

    // Locked, or of two changes at once one could end up stored and the other one running
    @Synchronized
    fun change(cron: String?) {
        if (cron != null && nextRun(cron) == null) {
            throw ErrorResponse
                .userError("'$cron' never runs. Use a cron expression like '0 4 * * *' for 04:00 every day")
        }
        transaction { ServerSettingsTable.update { it[scanCron] = cron } }
        current.value = cron
    }

    /** A changed schedule applies at once, also while this waits for the next run of the old one. */
    suspend fun onEachRun(run: () -> Unit): Nothing =
        current.collectLatest { cron ->
            while (cron != null) {
                val next = nextRun(cron) ?: break
                // In steps, because a delay does not notice when the system clock is changed
                while (clock.now() < next) delay(minOf(next - clock.now(), 1.minutes))
                run()
            }
        }
}
