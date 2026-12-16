package com.codephrex.chirp.orb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the transition policy that AndroidOrbHaptics relies on: a null timing array means
 * "leave the vibrator alone", never "cancel". AndroidOrbHaptics itself has no seam around
 * Vibrator, so the policy is what is covered here.
 */
class OrbHapticTransitionPolicyTest {
    @Test fun optOutAlwaysYieldsNoPulse() {
        for (previous in OrbState.values()) for (next in OrbState.values()) {
            assertNull(OrbHapticProfile.timings(previous, next, false))
        }
    }

    @Test fun repeatedStateNeverPulses() {
        for (state in OrbState.values()) assertNull(OrbHapticProfile.timings(state, state, true))
    }

    /** The states the policy gives a pulse, and the waveform for each. */
    private val pulses = mapOf(
        OrbState.TRANSMITTING to longArrayOf(0, 45),
        OrbState.RECEIVING to longArrayOf(0, 20, 55, 20),
        OrbState.CONNECTED to longArrayOf(0, 30),
        OrbState.TRANSITION to longArrayOf(0, 15),
        OrbState.BUSY to longArrayOf(0, 65),
        OrbState.ERROR to longArrayOf(0, 25, 45, 25, 45, 25)
    )

    @Test fun everyRealTransitionHasAPulse() {
        for ((next, expected) in pulses) {
            assertArrayEquals("Waveform for $next",
                expected, OrbHapticProfile.timings(OrbState.IDLE, next, true))
        }
    }

    @Test fun waveformsAlternateSilenceAndHaptics() {
        for (next in pulses.keys) {
            // Assert against the policy's own waveform, not a copy of it.
            val timings = OrbHapticProfile.timings(OrbState.IDLE, next, true) ?: continue
            assertEquals("$next waveform must start with a zero-length silent interval", 0L, timings[0])
            assertEquals("$next waveform must end on a haptic interval", 0, timings.size % 2)
            assertEquals("$next waveform must match the pinned profile", pulses.getValue(next).size, timings.size)
            for (index in timings.indices) {
                // Diagnose the whole waveform: a bare index in the message is unreadable.
                val shape = timings.joinToString(",", "[", "]")
                if (index % 2 == 0) {
                    assertEquals("$next silent interval at $index in $shape", 0L, timings[index])
                } else {
                    if (timings[index] <= 0L) throw AssertionError("$next haptic interval at $index is not positive in $shape")
                }
            }
        }
    }
}
