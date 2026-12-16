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

    /**
     * The states the policy gives a pulse, and the waveform for each. Single-element arrays:
     * this runner's JUnit reporter prints only the exception class and source line, so a
     * two-argument assertEquals on a Long would not say which value was wrong.
     */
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

    /**
     * Every waveform must be (silence, haptic) pairs: silence slots are zero-length and every
     * haptic slot is positive. One state per assertion, so the failing state is the one the
     * reported line names.
     */
    @Test fun waveformsAlternateSilenceAndHaptics() {
        for (next in pulses.keys) {
            val timings = OrbHapticProfile.timings(OrbState.IDLE, next, true)
                ?: throw AssertionError("${next}TransitionSilenceIsZero: missing waveform")
            for (index in timings.indices) {
                val value = longArrayOf(timings[index])
                if (index % 2 == 0) {
                    assertEquals("${next}TransitionSilenceIsZero", longArrayOf(0L), value)
                } else {
                    assertEquals("${next}TransitionHapticIsPositive", longArrayOf(1L), longArrayOf(if (value[0] > 0L) 1L else 0L))
                }
            }
        }
    }
}
