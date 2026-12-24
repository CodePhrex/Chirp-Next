package com.codephrex.chirp.orb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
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

    @Test fun neverMapsAHapticSlotToZero() {
        // A zero amplitude would turn a pulse into silence, which the policy never asks for.
        for (intensity in listOf(0, 1, 50, 100, 1000)) {
            val amplitudes = OrbHapticIntensity.amplitudes(longArrayOf(0, 45, 0, 45), intensity)
            assertTrue("intensity $intensity produced a zero haptic slot", amplitudes[1] >= 1)
            assertTrue("intensity $intensity produced a zero haptic slot", amplitudes[3] >= 1)
        }
    }

    @Test fun amplitudeTracksIntensityMonotonically() {
        var previous = 0
        for (intensity in listOf(1, 25, 50, 75, 100)) {
            val amplitude = OrbHapticIntensity.amplitudes(longArrayOf(0, 45), intensity)[1]
            assertTrue("intensity $intensity went backwards", amplitude >= previous)
            previous = amplitude
        }
    }
}
