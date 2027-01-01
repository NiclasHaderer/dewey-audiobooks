package io.dewey.server.schedules

import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.common.extensions.nextCronRun
import io.dewey.server.repositories.ServerSettingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** When all libraries are scanned. Without a cron they never are on a schedule. */
class ScanSchedule(
    private val clock: Clock = Clock.System,
) : KoinComponent {
    private val settings by inject<ServerSettingsRepository>()
    private val current by lazy { MutableStateFlow(settings.scanCron()) }

    val cron: String? get() = current.value

    fun nextRun(cron: String): Instant? = nextCronRun(cron, clock.now())

    // Locked, or of two changes at once one could end up stored and the other one running
    @Synchronized
    fun change(cron: String?) {
        if (cron != null && nextRun(cron) == null) {
            throw ErrorResponse
                .userError("'$cron' never runs. Use a cron expression like '0 4 * * *' for 04:00 every day")
        }
        settings.updateScanCron(cron)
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
