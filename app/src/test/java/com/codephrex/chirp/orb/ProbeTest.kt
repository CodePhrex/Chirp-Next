package com.codephrex.chirp.orb

import org.junit.Test

class ProbeTest {
    @Test fun probe() {
        throw RuntimeException("PROBE " + OrbState.values().joinToString(","))
    }
}
