package io.dewey.server.api

import io.dewey.openapi.ktor.Description
import io.dewey.openapi.ktor.ValidateObject
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.server.routing.RoutingContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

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
        override val libraryIds: List<Uuid>? = null,
    ) : StartJobs

    override suspend fun RoutingContext.validateBody() {
        if (libraryIds?.isEmpty() == true) {
            throw ErrorResponse.userError("Pick at least one library, or leave out libraryIds to run for all of them")
        }
    }
}
