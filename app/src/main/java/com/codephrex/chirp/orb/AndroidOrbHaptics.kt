package com.codephrex.chirp.orb

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Activity-owned adapter; call on the main thread and cancel on pause. */
internal class AndroidOrbHaptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

    fun transition(previous: OrbState, next: OrbState, enabled: Boolean, intensity: Int) {
        val timings = OrbHapticProfile.timings(previous, next, enabled)
        // Opted out or no transition: leave any vibration already running alone. Cancelling on a
        // no-op state update would cut off a pulse the user asked for a moment earlier.
        if (timings == null) return
        cancel()
        try {
            vibrator?.takeIf { it.hasVibrator() }?.let { device ->
                val effect = if (device.hasAmplitudeControl()) {
                    VibrationEffect.createWaveform(timings, OrbHapticIntensity.amplitudes(timings, intensity), -1)
                } else {
                    VibrationEffect.createWaveform(timings, -1)
                }
                device.vibrate(effect)
            }
        } catch (_: SecurityException) {
            // Haptics are optional; never interrupt microphone or rendering.
        }
    }

    fun cancel() {
        try {
            vibrator?.cancel()
        } catch (_: SecurityException) {
            // Optional hardware feedback.
        }
    }
}
