package com.codephrex.chirp.orb

internal object OrbHapticIntensity {
    fun amplitudes(timings: LongArray, intensity: Int): IntArray {
        val amplitude = (intensity.coerceIn(1, 100) * 255 / 100).coerceAtLeast(1)
        return IntArray(timings.size) { index -> if (index % 2 == 0) 0 else amplitude }
    }
}
