package com.codephrex.chirp.orb

import org.junit.Test

class ProbeTest {
    @Test fun probe() {
        throw AssertionError("PROBE " + OrbState.values().joinToString(","))
    }
}
