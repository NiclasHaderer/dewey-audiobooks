package io.dewey.server.api

import io.dewey.openapi.ktor.Description
import io.dewey.openapi.ktor.ValidateObject
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.jobqueue.JobType
import io.ktor.server.routing.RoutingContext
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class StartJobs(
    @Description("A reanalysis is a scan that reads every file again, not only new and changed ones")
    val type: JobType,
    @Description("The libraries to run the job for, or none for all of them")
    val libraryIds: List<Uuid>? = null,
) : ValidateObject {
    override suspend fun RoutingContext.validateBody() {
        if (type == JobType.FILE_CHANGES) throw ErrorResponse.userError("File changes run on their own")
        if (libraryIds?.isEmpty() == true) {
            throw ErrorResponse.userError("Pick at least one library, or leave out libraryIds to run for all of them")
        }
    }
}
