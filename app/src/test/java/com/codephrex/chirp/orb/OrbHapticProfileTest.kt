package com.codephrex.chirp.orb

import org.junit.Assert.*
import org.junit.Test

class OrbHapticProfileTest {
    @Test fun disabledAndRepeatedStatesAreSilent() {
        for (state in OrbState.values()) {
            assertNull(OrbHapticProfile.timings(OrbState.IDLE, state, false))
            assertNull(OrbHapticProfile.timings(state, state, true))
        }
    }
    @Test fun silentStatesAndPulseCountsMatchContract() {
        for (state in listOf(OrbState.IDLE, OrbState.DND, OrbState.OFFLINE))
            assertNull(OrbHapticProfile.timings(OrbState.ERROR, state, true))
        assertArrayEquals(longArrayOf(0, 20, 55, 20),
            OrbHapticProfile.timings(OrbState.IDLE, OrbState.RECEIVING, true))
        assertArrayEquals(longArrayOf(0, 25, 45, 25, 45, 25),
            OrbHapticProfile.timings(OrbState.IDLE, OrbState.ERROR, true))
    }
}
