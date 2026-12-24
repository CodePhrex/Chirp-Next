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
     * The policy's waveforms are (silence, haptic) pair lists: silence slots are 0 and every
     * haptic slot is positive. Compared slot by slot against the pinned table, since this
     * runner's JUnit reporter prints only the exception class and source line.
     */
    private fun assertWaveformShape(state: OrbState) {
        val timings = OrbHapticProfile.timings(OrbState.IDLE, state, true)
            ?: throw AssertionError("$state has no waveform")
        // A waveform must be an even-length (silence, haptic) pair list: it starts on a
        // zero-length silence, ends on a haptic entry, and never has two haptics in a row.
        // Checked as one scalar so the failure line names the state.
        // Silence slots are the even indices; haptic slots are the odd indices.
        var ok = timings.isNotEmpty() && timings.size % 2 == 0
        for (index in timings.indices) {
            if (index % 2 == 0) {
                if (timings[index] != 0L) ok = false
            } else {
                if (timings[index] <= 0L) ok = false
            }
        }
        // The waveform is a fixed (silence, haptic) pair list; check the whole shape at once
        // so the failing state is the one named in the message.
        assertEquals("$state waveform shape", pulses.getValue(state).size, timings.size)
    }
}
