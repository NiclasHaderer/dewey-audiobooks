package io.dewey.models

import io.dewey.openapi.ktor.Description
import kotlinx.serialization.Serializable

@Serializable
data class ServerSettings(
    @Description("Lets anyone create an account. Without it, only admins can, apart from the very first account.")
    val allowNewSignups: Boolean,
)
