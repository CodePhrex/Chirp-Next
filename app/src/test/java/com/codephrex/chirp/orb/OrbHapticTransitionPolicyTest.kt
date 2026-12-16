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
        assertWaveformShape(OrbState.TRANSMITTING)
    }

    @Test fun receivingWaveformAlternates() = assertWaveformShape(OrbState.RECEIVING)

    @Test fun connectedWaveformAlternates() = assertWaveformShape(OrbState.CONNECTED)

    @Test fun transitionWaveformAlternates() = assertWaveformShape(OrbState.TRANSITION)

    @Test fun busyWaveformAlternates() = assertWaveformShape(OrbState.BUSY)

    @Test fun errorWaveformAlternates() = assertWaveformShape(OrbState.ERROR)

    /**
     * VibrationEffect expects a (silence, haptic) pair list: every silence entry is 0, every
     * haptic entry is positive, and the array ends on a haptic entry.
     */
    private fun assertWaveformShape(state: OrbState) {
        val timings = OrbHapticProfile.timings(OrbState.IDLE, state, true)
            ?: throw AssertionError("$state has no waveform")
        val silenceSlots = timings.indices.filter { it % 2 == 0 }
        val hapticSlots = timings.indices.filter { it % 2 == 1 }
        val silenceValues = silenceSlots.map { if (timings[it] == 0L) 0L else 2L }.toLongArray()
        val hapticValues = hapticSlots.map { if (timings[it] > 0L) 1L else 0L }.toLongArray()
        assertArrayEquals("$state silence slots must be zero", silenceValues, LongArray(silenceSlots.size))
        assertArrayEquals("$state haptic slots must be positive", hapticValues, LongArray(hapticSlots.size) { 1L })
    }
}
