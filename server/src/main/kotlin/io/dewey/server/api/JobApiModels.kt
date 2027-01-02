package io.dewey.server.api

import io.dewey.openapi.ktor.Description
import io.dewey.openapi.ktor.ValidateObject
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.server.routing.RoutingContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class JobSchedule(
    @Description("The cron expression all libraries are scanned by, or none if they are not scanned on a schedule")
    val scanCron: String?,
    val nextScanAt: Instant?,
    @Description("The time zone of the server, which the cron expression is in")
    val timeZone: String,
)

@Serializable
data class UpdateJobSchedule(
    @Description("A cron expression like '0 4 * * *', or null to not scan on a schedule")
    val scanCron: String?,
)

@Serializable
data class JobSchedulePreview(
    @Description("None if the cron expression is wrong or never runs")
    val nextScanAt: Instant?,
)

@Serializable
sealed interface StartJobs : ValidateObject {
    @Description("The libraries to run the job for, or none for all of them")
    val libraryIds: List<Uuid>?

    @Serializable
    @SerialName("scan")
    data class Scan(
        @Description("Read every file again, not only new and changed ones")
        val reanalyze: Boolean = false,
        override val libraryIds: List<Uuid>? = null,
    ) : StartJobs

    @Serializable
    @SerialName("auto-match")
    data class AutoMatch(
        @Description("Match everything again, not only what has no match yet")
        val rematch: Boolean = false,
        override val libraryIds: List<Uuid>? = null,
    ) : StartJobs

    override suspend fun RoutingContext.validateBody() {
        if (libraryIds?.isEmpty() == true) {
            throw ErrorResponse.userError("Pick at least one library, or leave out libraryIds to run for all of them")
        }
    }
}
