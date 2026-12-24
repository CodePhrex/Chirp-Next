package com.codephrex.chirp.orb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Structural guards; Android runtime QA additionally requires a completed GL frame. */
class HdrShaderContractTest {
    @Test fun scenePreservesOverbrightLinearLight() {
        val fragment = LiquidShaders.fragment
        assertTrue(fragment.contains("fragColor = vec4(max(color,vec3(0.0)),1.0)"))
        assertFalse(fragment.contains("clamp(color,0.0,1.0)"))
        assertFalse(fragment.contains("color / (vec3(1.0)"))
    }

    @Test fun extractionAndBlurHaveDistinctUniformContracts() {
        assertTrue(BloomShaders.extract.contains("uniform float uThreshold"))
        assertTrue(BloomShaders.extract.contains("uniform sampler2D uScene"))
        assertFalse(BloomShaders.extract.contains("uTexelDirection"))
        assertFalse(BloomShaders.extract.contains("uSource"))
        assertTrue(BloomShaders.blur.contains("uniform vec2 uTexelDirection"))
        assertTrue(BloomShaders.blur.contains("uniform sampler2D uSource"))
        assertFalse(BloomShaders.blur.contains("uThreshold"))
    }
}
