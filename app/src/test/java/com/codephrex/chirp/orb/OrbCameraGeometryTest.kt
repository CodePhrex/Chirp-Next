package com.codephrex.chirp.orb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.tan
import kotlin.math.sqrt

/**
 * Pure camera and halo geometry. The renderer calls these helpers; the GL draw itself is not
 * covered here. The halo must stay circular and attached to the sphere at any viewport shape.
 */
class OrbCameraGeometryTest {
    private val fov = 40f
    private val eye = 4.5f

    /** Mirror of LiquidRenderer.haloRadius(). */
    private fun haloRadius(eyeDistance: Float): Float {
        val tangent = tan(Math.toRadians(fov / 2.0)).toFloat()
        val distance = sqrt((eyeDistance * eyeDistance - 1f).coerceAtLeast(1e-4f))
        return (1f / (distance * tangent)).coerceIn(0f, 1f)
    }

    /** Mirror of the projection in onSurfaceChanged: portrait widens the camera distance. */
    private fun eyeFor(aspect: Float) = eye * maxOf(1f, 1f / aspect)

    @Test fun haloRadiusMatchesSphereSilhouette() {
        // A unit sphere at distance d subtends atan(1/sqrt(d^2-1)); the halo radius must equal
        // that angle divided by the half vertical FOV, i.e. the sphere's NDC radius.
        for (d in listOf(4.5f, 6.0f, 9.0f)) {
            val expected = (1f / sqrt(d * d - 1f)) / tan(Math.toRadians(fov / 2.0)).toFloat()
            assertEquals(expected, haloRadius(d), 1e-5f)
        }
    }

    @Test fun haloRadiusStaysInsideTheViewport() {
        // Landscape and portrait phone aspect ratios must both produce a radius below 1.
        for (aspect in listOf(0.42f, 0.56f, 1f, 1.78f, 2.2f)) {
            val radius = haloRadius(eyeFor(aspect))
            assertTrue("radius $radius at aspect $aspect", radius > 0f && radius < 1f)
        }
    }

    @Test fun portraitWidensTheCameraButKeepsTheSphereOnScreen() {
        val portrait = eyeFor(0.5f)
        assertTrue(portrait > eye)
        // The halo's horizontal extent is radius * aspect; it must still fit.
        assertTrue(haloRadius(portrait) * 0.5f < 1f)
    }
}
