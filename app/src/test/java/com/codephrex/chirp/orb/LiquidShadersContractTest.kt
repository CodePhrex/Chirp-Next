package com.codephrex.chirp.orb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Source-level regression checks; not a substitute for GLES compilation or pixel QA. */
class LiquidShadersContractTest {
    @Test fun vertexRetainsAudioInputsAndSurfaceOutput() {
        val source = LiquidShaders.vertex
        assertTrue(source.startsWith("#version 300 es"))
        for (token in listOf("uniform float uAmplitude;", "uniform vec3 uBands;",
            "clamp(uAmplitude", "clamp(uBands", "out vec3 vSurface;", "gl_Position")) {
            assertTrue("Missing vertex contract: $token", source.contains(token))
        }
    }

    @Test fun fragmentRetainsOpticalPipeline() {
        val source = LiquidShaders.fragment
        assertTrue(source.startsWith("#version 300 es"))
        for (token in listOf("in vec3 vSurface;", "uniform vec3 uEye;", "uniform vec3 uTint;",
            "dFdx(vSurface)", "dFdy(vSurface)", "refract(-v,n", "refract(ray,-exitNormal",
            "environment(reflect", "absorption", "mix(transmitted,reflected,f)",
            "1.0/2.2", "fragColor")) {
            assertTrue("Missing optical stage: $token", source.contains(token))
        }
    }

    @Test fun studioStripAvoidsUndefinedNegativeBasePow() {
        val source = LiquidShaders.fragment
        assertTrue(source.contains("stripOffset*stripOffset"))
        assertFalse("pow() on a possibly negative base is undefined in GLSL ES 3.00",
            source.contains("pow(d.x+0.38"))
    }

    @Test fun noNormalizeOfPossiblyDegenerateNormal() {
        val source = LiquidShaders.fragment
        assertTrue("Derivative normal needs a degeneracy guard",
            source.contains("dot(n,n)<0.5"))
    }

    @Test fun gammaEncodeClampsInput() {
        assertTrue(LiquidShaders.fragment.contains("pow(clamp(color,0.0,1.0)"))
    }
}
