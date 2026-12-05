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
    val type: JobType,
    @Description("Read every file again, not only new and changed ones. Only for scans.")
    val reanalyze: Boolean = false,
    @Description("The libraries to run the job for, or none for all of them")
    val libraryIds: List<Uuid>? = null,
) : ValidateObject {
    override suspend fun RoutingContext.validateBody() {
        when {
            type == JobType.FILE_CHANGES -> throw ErrorResponse.userError("File changes run on their own")
            reanalyze && type != JobType.SCAN -> throw ErrorResponse.userError("Only a scan can reanalyze files")
        }
        if (libraryIds?.isEmpty() == true) {
            throw ErrorResponse.userError("Pick at least one library, or leave out libraryIds to run for all of them")
        }
    }
}
