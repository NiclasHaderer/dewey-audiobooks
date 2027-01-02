package io.dewey.app

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.serialization.Serializable
import kotlin.math.sqrt

// Tells when someone moves or unlocks the phone or changes its volume. The accelerometer needs power, so this only
// listens while it is told to.
class PhoneActivity(
    private val context: Context,
    private val onActivity: () -> Unit,
) {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)

    private var motion: Motion? = null

    // Android does not tell an app about touches in other apps, but a phone that is on and unlocked is being used.
    val inUse get() = power.isInteractive && !keyguard.isKeyguardLocked

    private val movements =
        object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val (x, y, z) = event.values
                if (motion?.moved(x, y, z) == true) onActivity()
            }

            override fun onAccuracyChanged(
                sensor: Sensor,
                accuracy: Int,
            ) = Unit
        }

    private val broadcasts =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) = onActivity()
        }

    // Stops listening without a sensitivity.
    fun listen(sensitivity: MotionSensitivity?) {
        if (sensitivity == motion?.sensitivity) return
        if (motion != null) {
            sensors.unregisterListener(movements)
            context.unregisterReceiver(broadcasts)
        }
        motion = sensitivity?.let(::Motion)
        if (motion == null) return
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensors.registerListener(movements, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(VOLUME_CHANGED) }
        // The lock screen is an app of its own, so only an exported receiver hears of an unlock. Android lets no
        // other app send these broadcasts.
        ContextCompat.registerReceiver(context, broadcasts, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    private companion object {
        // Android sends this for the volume buttons but leaves it out of its public API.
        const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    }
}

// The threshold is how far a reading has to be from the one it is compared with, in m/s^2. Turning the phone by
// about 30, 12 or 6 degrees gets there.
@Serializable
enum class MotionSensitivity(
    val threshold: Float,
) {
    LOW(5f),
    MEDIUM(2f),
    HIGH(1f),
}

// Compares the accelerometer with the reading that last counted as a movement, or the first one. Gravity is part of
// each reading, so a slow turn counts as well as a shake.
class Motion(
    val sensitivity: MotionSensitivity,
) {
    private var last: Triple<Float, Float, Float>? = null

    fun moved(
        x: Float,
        y: Float,
        z: Float,
    ): Boolean {
        val (lastX, lastY, lastZ) = last ?: Triple(x, y, z).also { last = it }
        val dx = x - lastX
        val dy = y - lastY
        val dz = z - lastZ
        if (sqrt(dx * dx + dy * dy + dz * dz) < sensitivity.threshold) return false
        last = Triple(x, y, z)
        return true
    }
}
