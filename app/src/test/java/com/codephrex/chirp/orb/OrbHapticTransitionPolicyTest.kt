package com.codephrex.chirp.orb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    @Test fun everyRealTransitionHasAPulse() {
        for (next in OrbState.values()) {
            if (next in listOf(OrbState.IDLE, OrbState.DND, OrbState.OFFLINE)) continue
            assertNotNull("Missing pulse for $next", OrbHapticProfile.timings(OrbState.CONNECTED, next, true))
        }
    }

    @Test fun waveformsAlternateSilenceAndHaptics() {
        for (next in OrbState.values()) {
            val timings = OrbHapticProfile.timings(OrbState.IDLE, next, true) ?: continue
            assertTrue("$next waveform must start with a silent interval", timings[0] == 0L)
            for (index in timings.indices) {
                if (index % 2 == 0) assertTrue("$next silent interval must be zero length", timings[index] == 0L)
                else assertTrue("$next haptic interval must be positive", timings[index] > 0L)
            }
        }
    }
}
