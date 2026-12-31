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

private const val AUTO_SLEEP = "Starts a sleep timer by itself when a book plays in the Android app between two times"

private const val RESET_SLEEP_ON_ACTIVITY =
    "Starts a running sleep timer over when the phone with the Android app is moved, unlocked or used"

private const val MOTION_SENSITIVITY =
    "How easily movement starts the sleep timer over. The higher it is, the less movement it takes"

private val TIME = Regex("([01]\\d|2[0-3]):[0-5]\\d")

@Serializable
data class AutoSleepSettings(
    val enabled: Boolean,
    @Description("Local time like 22:00")
    val from: String,
    @Description("Local time like 06:00, on the next day if it is earlier than `from`")
    val to: String,
    @Description("How long the sleep timer runs")
    val minutes: Int,
)

enum class MotionSensitivity {
    LOW,
    MEDIUM,
    HIGH,
}

@Serializable
data class AppSettings(
    val wholeBookProgress: Boolean,
    @Description(CONTINUE_LISTENING_WEEKS)
    val continueListeningWeeks: Int,
    @Description(AUTO_SLEEP)
    val autoSleep: AutoSleepSettings,
    @Description(RESET_SLEEP_ON_ACTIVITY)
    val resetSleepOnActivity: Boolean,
    @Description(MOTION_SENSITIVITY)
    val motionSensitivity: MotionSensitivity,
)

@Serializable
data class AppSettingsUpdate(
    val wholeBookProgress: Patch<Boolean> = Patch.Absent,
    @Description(CONTINUE_LISTENING_WEEKS)
    val continueListeningWeeks: Patch<Int> = Patch.Absent,
    @Description(AUTO_SLEEP)
    val autoSleep: Patch<AutoSleepSettings> = Patch.Absent,
    @Description(RESET_SLEEP_ON_ACTIVITY)
    val resetSleepOnActivity: Patch<Boolean> = Patch.Absent,
    @Description(MOTION_SENSITIVITY)
    val motionSensitivity: Patch<MotionSensitivity> = Patch.Absent,
) : ValidateObject {
    override suspend fun RoutingContext.validateBody() {
        continueListeningWeeks.ifSet {
            if (it < 1) throw ErrorResponse.userError("Books have to stay in continue listening for at least 1 week")
        }
        autoSleep.ifSet {
            if (!TIME.matches(it.from) || !TIME.matches(it.to)) {
                throw ErrorResponse.userError("The automatic sleep timer needs times like 22:00")
            }
            if (it.minutes < 1) throw ErrorResponse.userError("The automatic sleep timer needs at least 1 minute")
        }
    }
}
