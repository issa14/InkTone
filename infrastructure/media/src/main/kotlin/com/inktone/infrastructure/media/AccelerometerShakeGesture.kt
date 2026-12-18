package com.inktone.infrastructure.media

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.inktone.domain.service.ShakeGesture
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Secousse lue à l'accéléromètre, sans permission ; vibration de confirmation. */
@Singleton
class AccelerometerShakeGesture @Inject constructor(
    @ApplicationContext private val context: Context,
) : ShakeGesture {

    override fun shakes(): Flow<Unit> = callbackFlow {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorManager == null || accelerometer == null) {
            awaitClose()
            return@callbackFlow
        }
        val detector = ShakeDetector()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val (x, y, z) = event.values
                if (detector.onSample(x, y, z, event.timestamp)) trySend(Unit)
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        awaitClose { sensorManager.unregisterListener(listener) }
    }

    override fun confirm() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(CONFIRM_VIBRATION_MS, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private companion object {
        const val CONFIRM_VIBRATION_MS = 60L
    }
}

/**
 * Reconnaît une secousse : [PEAKS] pics d'accélération au-delà de [THRESHOLD_G] fois la pesanteur
 * en moins de [WINDOW_NS]. Un seul pic (téléphone posé un peu fort, lecteur qui se retourne) ne
 * suffit pas. Après une secousse, [COOLDOWN_NS] de silence : un même geste ne compte qu'une fois.
 */
internal class ShakeDetector {
    private val peaks = ArrayDeque<Long>()
    private var lastShakeNs = Long.MIN_VALUE / 2
    private var lastPeakNs = Long.MIN_VALUE / 2

    fun onSample(x: Float, y: Float, z: Float, timestampNs: Long): Boolean {
        if (timestampNs - lastShakeNs < COOLDOWN_NS) return false
        val gForce = Math.sqrt((x * x + y * y + z * z).toDouble()) / SensorManager.GRAVITY_EARTH
        if (gForce < THRESHOLD_G) return false
        // Les échantillons d'un même pic se suivent : un pic ne compte qu'une fois.
        if (timestampNs - lastPeakNs < PEAK_SEPARATION_NS) {
            lastPeakNs = timestampNs
            return false
        }
        lastPeakNs = timestampNs
        peaks.addLast(timestampNs)
        while (peaks.isNotEmpty() && timestampNs - peaks.first() > WINDOW_NS) peaks.removeFirst()
        if (peaks.size < PEAKS) return false
        peaks.clear()
        lastShakeNs = timestampNs
        return true
    }

    companion object {
        const val THRESHOLD_G = 2.2
        const val PEAKS = 3
        const val WINDOW_NS = 1_000_000_000L
        const val PEAK_SEPARATION_NS = 80_000_000L
        const val COOLDOWN_NS = 1_500_000_000L
    }
}
