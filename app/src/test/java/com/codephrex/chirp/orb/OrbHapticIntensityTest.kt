package com.codephrex.chirp.orb

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class OrbHapticIntensityTest {
    @Test fun preservesSilentIntervals() {
        assertArrayEquals(intArrayOf(0, 127, 0, 127),
            OrbHapticIntensity.amplitudes(longArrayOf(0, 20, 55, 20), 50))
    }
    @Test fun clampsOutOfRangeIntensity() {
        assertArrayEquals(intArrayOf(0, 2), OrbHapticIntensity.amplitudes(longArrayOf(0, 45), -1))
        assertArrayEquals(intArrayOf(0, 255), OrbHapticIntensity.amplitudes(longArrayOf(0, 45), 101))
    }
}
