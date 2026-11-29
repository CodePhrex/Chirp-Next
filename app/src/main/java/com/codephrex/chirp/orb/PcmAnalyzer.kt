package com.codephrex.chirp.orb

import kotlin.math.*

/** Bounded, bounded-cost analysis of a mono PCM16 frame. No recording or storage. */
internal object PcmAnalyzer {
    data class Frame(val amplitude: Float, val low: Float, val mid: Float, val high: Float)
    fun analyze(samples: ShortArray, count: Int, sampleRate: Int): Frame {
        require(count in 0..minOf(samples.size, 4096))
        require(sampleRate >= 8000)
        if (count < 2) return Frame(0f, 0f, 0f, 0f)
        var mean = 0.0
        for (i in 0 until count) mean += samples[i] / 32768.0
        mean /= count
        var energy = 0.0
        for (i in 0 until count) {
            val x = samples[i] / 32768.0 - mean
            energy += x * x
        }
        fun band(vararg frequencies: Int): Float {
            var peak = 0.0
            for (frequency in frequencies) {
                if (frequency >= sampleRate / 2) continue
                val omega = 2.0 * PI * frequency / sampleRate
                val coefficient = 2.0 * cos(omega)
                var a = 0.0
                var b = 0.0
                for (i in 0 until count) {
                    val window = 0.5 - 0.5 * cos(2.0 * PI * i / (count - 1))
                    val next = (samples[i] / 32768.0 - mean) * window + coefficient * a - b
                    b = a
                    a = next
                }
                val power = (a * a + b * b - coefficient * a * b).coerceAtLeast(0.0)
                peak = maxOf(peak, 4.0 * sqrt(power) / count)
            }
            return peak.coerceIn(0.0, 1.0).toFloat()
        }
        return Frame((sqrt(energy / count) * 3.0).coerceIn(0.0, 1.0).toFloat(),
            band(125, 250, 500), band(750, 1000, 1500), band(2000, 3000, 3500))
    }
}
