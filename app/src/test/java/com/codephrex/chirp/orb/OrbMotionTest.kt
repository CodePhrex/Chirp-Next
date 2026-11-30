package com.codephrex.chirp.orb
import org.junit.Assert.*
import org.junit.Test
class OrbMotionTest {
    @Test fun offlineIsNearlyStill() {
        assertTrue(OrbMotion.envelope(OrbState.OFFLINE).speed < .1f)
    }
    @Test fun audioOnlyForActiveStates() {
        for (state in OrbState.values()) {
            val expected = if (state == OrbState.TRANSMITTING || state == OrbState.RECEIVING) 1f else 0f
            assertEquals(expected, OrbMotion.envelope(state).audioGain, 0f)
        }
    }
}
