package io.dewey.models

import io.dewey.openapi.common.Patch
import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    val wholeBookProgress: Boolean,
)

@Serializable
data class AppSettingsUpdate(
    val wholeBookProgress: Patch<Boolean> = Patch.Absent,
)
