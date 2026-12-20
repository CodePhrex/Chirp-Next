package com.codephrex.chirp.orb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source-level checks for the linear-light post chain. The GL passes themselves need a device.
 */
class BloomShadersContractTest {
    private val sources = listOf(
        "vertex" to BloomShaders.vertex,
        "extract" to BloomShaders.extract,
        "blur" to BloomShaders.blur,
        "composite" to BloomShaders.composite
    )

    @Test fun everyStageIsGles3() {
        for ((name, source) in sources) {
            assertTrue("$name must declare #version 300 es", source.startsWith("#version 300 es"))
        }
    }

    @Test fun fragmentStagesWriteFragColor() {
        for ((name, source) in sources.drop(1)) {
            assertTrue("$name must write fragColor", source.contains("fragColor"))
        }
    }

    @Test fun fullscreenVertexDerivesPositionFromVertexId() {
        val vertex = BloomShaders.vertex
        assertTrue(vertex.contains("gl_VertexID"))
        assertTrue(vertex.contains("gl_Position"))
        assertFalse("fullscreen triangle must not need a vertex buffer", vertex.contains("in vec3"))
    }

    @Test fun blurIsSeparableAndNormalised() {
        val blur = BloomShaders.blur
        assertTrue(blur.contains("uTexelDirection"))
        // A separable kernel must sample on both sides of the centre tap.
        assertTrue(blur.contains("uv+uTexelDirection"))
        assertTrue(blur.contains("uv-uTexelDirection"))
        assertTrue("the kernel must have a centre weight", blur.contains("0.227027"))
    }

    @Test fun compositeClampsBeforeTheTransferCurve() {
        val composite = BloomShaders.composite
        assertTrue(composite.contains("clamp(1.0-exp(-linear"))
        assertTrue(composite.contains("max(mapped,vec3(0.0))"))
        assertFalse("pow() must not see a negative base", composite.contains("pow(mapped"))
    }
}
