package com.codephrex.chirp.orb

/** Maps a user-facing 1..100 intensity onto per-slot vibration amplitudes. */
internal object OrbHapticIntensity {
    /**
     * Amplitudes for a (silence, haptic) waveform: silence slots stay 0, haptic slots get the
     * scaled intensity. [intensity] is clamped to 1..100 and never maps to 0, so a haptic slot
     * cannot silently become a silence.
     */
    fun amplitudes(timings: LongArray, intensity: Int): IntArray {
        val amplitude = (intensity.coerceIn(1, 100) * 255 / 100).coerceAtLeast(1)
        return IntArray(timings.size) { index -> if (index % 2 == 0) 0 else amplitude }
    }
}
