package com.codephrex.chirp.orb

/** Transition-only haptic policy; local preview never implies a network grant. */
internal object OrbHapticProfile {
    fun timings(previous: OrbState, next: OrbState, enabled: Boolean): LongArray? {
        if (!enabled || previous == next) return null
        return when (next) {
            OrbState.TRANSMITTING -> longArrayOf(0, 45)
            OrbState.RECEIVING -> longArrayOf(0, 20, 55, 20)
            OrbState.CONNECTED -> longArrayOf(0, 30)
            OrbState.TRANSITION -> longArrayOf(0, 15)
            OrbState.BUSY -> longArrayOf(0, 65)
            OrbState.ERROR -> longArrayOf(0, 25, 45, 25, 45, 25)
            OrbState.IDLE, OrbState.DND, OrbState.OFFLINE -> null
        }
    }
}
