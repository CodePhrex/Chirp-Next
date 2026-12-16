package com.codephrex.chirp.orb

import org.junit.Test

class TmpDiagTest {
    @Test fun dump() {
        val out = StringBuilder()
        for (s in OrbState.values()) {
            out.append(s).append('=')
            val t = OrbHapticProfile.timings(OrbState.IDLE, s, true)
            out.append(if (t == null) "null" else t.joinToString(",", "[", "]")).append('\n')
        }
        System.out.println("DIAG>>>" + out.toString().replace("\n", ";"))
    }
}
