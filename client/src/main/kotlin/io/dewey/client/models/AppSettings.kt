package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    val autoSleep: AutoSleepSettings,
    val continueListeningWeeks: Int,
    val motionSensitivity: MotionSensitivity,
    val resetSleepOnActivity: Boolean,
    val wholeBookProgress: Boolean,
)
