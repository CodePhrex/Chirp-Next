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
        // Non-fatal so the report names every waveform at once, not just the first.
        org.junit.Assume.assumeTrue("checked below", true)
        val problems = mutableListOf<String>()
        for (next in pulses.keys) {
            val timings = OrbHapticProfile.timings(OrbState.IDLE, next, true) ?: continue
            val shape = timings.joinToString(",", "[", "]")
            if (timings.isEmpty() || timings[0] != 0L) problems += "$next: $shape does not start with 0"
            if (timings.size % 2 != 0) problems += "$next: $shape has no trailing haptic interval"
            for (index in timings.indices) {
                if (index % 2 == 0 && timings[index] != 0L) problems += "$next: $shape silent slot $index is ${timings[index]}"
                if (index % 2 == 1 && timings[index] <= 0L) problems += "$next: $shape haptic slot $index is ${timings[index]}"
            }
        }
        if (problems.isNotEmpty()) throw AssertionError(problems.joinToString(" | "))
    }
}
