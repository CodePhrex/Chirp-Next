package com.codephrex.chirp.orb
import org.junit.Assert.*
import org.junit.Test
class OrbPaletteTest {
    @Test fun allStatesHaveDistinctBoundedTints() {
        val tints = OrbState.values().map { OrbPalette.tint(it) }
        assertEquals(9, tints.toSet().size)
        assertTrue(tints.all { listOf(it.r, it.g, it.b).all { c -> c in 0f..1f } })
    }
    @Test fun localActiveTintIsCyan() {
        assertEquals(OrbTint(0f, .85f, 1f), OrbPalette.tint(OrbState.TRANSMITTING))
    }
}
