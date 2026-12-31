package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    val autoSleep: AutoSleep,
    val continueListeningWeeks: Int,
    val wholeBookProgress: Boolean,
)
