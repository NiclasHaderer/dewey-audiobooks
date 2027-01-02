package io.dewey.client.models

import io.dewey.openapi.common.Patch
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class AppSettingsUpdate(
    @EncodeDefault(EncodeDefault.Mode.NEVER) val autoSleep: Patch<AutoSleepSettings> = Patch.Absent,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val continueListeningWeeks: Patch<Int> = Patch.Absent,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val motionSensitivity: Patch<MotionSensitivity> = Patch.Absent,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val resetSleepOnActivity: Patch<Boolean> = Patch.Absent,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val wholeBookProgress: Patch<Boolean> = Patch.Absent,
)
