package com.codephrex.chirp.orb

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class PcmAnalyzerTest {
    @Test fun silenceAndDcAreZero() {
        for (value in listOf(0, 12000)) {
            val frame = PcmAnalyzer.analyze(ShortArray(1024) { value.toShort() }, 1024, 16000)
            assertEquals(0f, frame.amplitude, 0.0001f)
            assertEquals(0f, frame.low + frame.mid + frame.high, 0.0001f)
        }
    }
    @Test fun tonesSelectExpectedBand() {
        for ((index, frequency) in listOf(250, 1000, 3000).withIndex()) {
            val samples = ShortArray(1024) { (12000 * sin(2 * PI * frequency * it / 16000)).toInt().toShort() }
            val frame = PcmAnalyzer.analyze(samples, samples.size, 16000)
            val bands = listOf(frame.low, frame.mid, frame.high)
            assertTrue(frame.amplitude > 0.5f)
            assertTrue(bands[index] > 0.25f)
            assertTrue(bands.withIndex().filter { it.index != index }.all { it.value < 0.05f })
        }
    }
    @Test fun emptyFrameIsSilent() {
        assertEquals(0f, PcmAnalyzer.analyze(shortArrayOf(), 0, 16000).amplitude, 0f)
    }
}
