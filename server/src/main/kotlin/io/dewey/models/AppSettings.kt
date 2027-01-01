package io.dewey.models

import io.dewey.openapi.common.Patch
import io.dewey.openapi.common.ifSet
import io.dewey.openapi.ktor.Description
import io.dewey.openapi.ktor.ValidateObject
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.server.routing.RoutingContext
import kotlinx.serialization.Serializable

private const val CONTINUE_LISTENING_WEEKS =
    "A book not listened to for this many weeks drops out of continue listening, but keeps its position"

@Serializable
data class AppSettings(
    val wholeBookProgress: Boolean,
    @Description(CONTINUE_LISTENING_WEEKS)
    val continueListeningWeeks: Int,
)

@Serializable
data class AppSettingsUpdate(
    val wholeBookProgress: Patch<Boolean> = Patch.Absent,
    @Description(CONTINUE_LISTENING_WEEKS)
    val continueListeningWeeks: Patch<Int> = Patch.Absent,
) : ValidateObject {
    override suspend fun RoutingContext.validateBody() {
        continueListeningWeeks.ifSet {
            if (it < 1) throw ErrorResponse.userError("Books have to stay in continue listening for at least 1 week")
        }
    }
}
