package com.codephrex.chirp.orb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * JVM port of the vertex-stage normal basis. The shader cannot be run here, but the basis and
 * the handedness across the |p.y| = 0.9 switch can: that is where a lighting seam would appear.
 */
class LiquidNormalBasisTest {
    private data class V3(val x: Double, val y: Double, val z: Double) {
        operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
        operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
        operator fun times(s: Double) = V3(x * s, y * s, z * s)
        fun dot(o: V3) = x * o.x + y * o.y + z * o.z
        fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
        fun length() = sqrt(dot(this))
        fun normalized(): V3 {
            val l = length()
            return V3(x / l, y / l, z / l)
        }
    }

    private fun unit(theta: Double, phi: Double) =
        V3(sin(theta) * cos(phi), cos(theta), sin(theta) * sin(phi)).normalized()

    /** Mirrors LiquidShaders.vertex: radius() with a fixed time and no audio. */
    private fun radius(p: V3, time: Double = 1.0): Double =
        1.0 + 0.012 * sin(2.0 * time) +
            (0.018 + 0.10 * 0.5) * sin(5.0 * p.y + 3.0 * p.x - 2.0 * time) +
            0.045 * 0.4 * sin(7.0 * p.z + time) +
            0.025 * 0.3 * sin(11.0 * p.x - 3.0 * time) +
            0.015 * 0.2 * sin(17.0 * p.y + 4.0 * time)

    /** Mirrors LiquidShaders.vertex: deformedNormal(), including the basis switch at |p.y| = 0.9. */
    private fun deformedNormal(p: V3): V3 {
        val axis = if (abs(p.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)
        val t = axis.cross(p).normalized()
        val b = p.cross(t).normalized()
        val e = 0.002
        val pt = (p + t * e).normalized()
        val mt = (p - t * e).normalized()
        val pb = (p + b * e).normalized()
        val mb = (p - b * e).normalized()
        val dt = pt * radius(pt) - mt * radius(mt)
        val db = pb * radius(pb) - mb * radius(mb)
        val n = dt.cross(db)
        return if (n.dot(n) < 1e-20) p else n.normalized()
    }

    @Test fun normalPointsOutwardEverywhere() {
        for (ring in 1 until 48) {
            val theta = Math.PI * ring / 48
            for (segment in 0 until 64) {
                val p = unit(theta, 2 * Math.PI * segment / 64)
                assertTrue("normal flipped outward at ring $ring segment $segment",
                    deformedNormal(p).dot(p) > 0.5)
            }
        }
    }

    @Test fun noSeamAcrossTheBasisSwitch() {
        // Sweep only through the switch at |p.y| = 0.9 and require neighbouring normals to stay
        // continuous. A flipped cross-product handedness shows up here as a jump of radians.
        val previous = arrayOfNulls<V3>(4)
        var worst = 0.0
        for (step in 0..2000) {
            val y = 0.85 + 0.10 * step / 2000.0
            val xz = sqrt((1.0 - y * y).coerceAtLeast(0.0))
            for ((index, angle) in listOf(0.0, Math.PI / 2, Math.PI, 3 * Math.PI / 2).withIndex()) {
                val p = V3(xz * cos(angle), y, xz * sin(angle)).normalized()
                val n = deformedNormal(p)
                previous[index]?.let {
                    worst = maxOf(worst, acos(it.dot(n).coerceIn(-1.0, 1.0)))
                }
                previous[index] = n
            }
        }
        assertTrue("handedness seam across |p.y| = 0.9: $worst rad", worst < 0.05)
    }

    @Test fun polesStayFinite() {
        for (p in listOf(V3(0.0, 1.0, 0.0), V3(0.0, -1.0, 0.0))) {
            val n = deformedNormal(p)
            assertTrue(n.length() > 0.5)
            assertTrue(n.dot(p) > 0.5)
        }
    }
}
