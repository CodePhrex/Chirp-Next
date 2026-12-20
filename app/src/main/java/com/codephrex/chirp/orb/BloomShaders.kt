package com.codephrex.chirp.orb

/** Linear-light postprocessing shaders. Compile and bind on the GL thread. */
internal object BloomShaders {
    val vertex = """#version 300 es
        out vec2 uv;
        void main() {
            vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
            uv = p;
            gl_Position = vec4(p*2.0-1.0,0.0,1.0);
        }
    """.trimIndent()
    val extract = """#version 300 es
        precision highp float;
        in vec2 uv;
        uniform sampler2D uScene;
        uniform float uThreshold;
        out vec4 fragColor;
        void main() {
            vec3 c = max(texture(uScene,uv).rgb,vec3(0.0));
            float brightness = max(c.r,max(c.g,c.b));
            float threshold = max(uThreshold,0.001);
            float knee = threshold*0.5;
            float soft = clamp(brightness-threshold+knee,0.0,2.0*knee);
            soft = soft*soft/(4.0*knee);
            float contribution = max(soft,brightness-threshold)/max(brightness,0.0001);
            fragColor = vec4(c*contribution,1.0);
        }
    """.trimIndent()
    val blur = """#version 300 es
        precision highp float;
        in vec2 uv;
        uniform sampler2D uSource;
        uniform vec2 uTexelDirection;
        out vec4 fragColor;
        void main() {
            vec3 c = texture(uSource,uv).rgb*0.227027;
            c += (texture(uSource,uv+uTexelDirection).rgb+
                  texture(uSource,uv-uTexelDirection).rgb)*0.1945946;
            c += (texture(uSource,uv+2.0*uTexelDirection).rgb+
                  texture(uSource,uv-2.0*uTexelDirection).rgb)*0.1216216;
            c += (texture(uSource,uv+3.0*uTexelDirection).rgb+
                  texture(uSource,uv-3.0*uTexelDirection).rgb)*0.054054;
            c += (texture(uSource,uv+4.0*uTexelDirection).rgb+
                  texture(uSource,uv-4.0*uTexelDirection).rgb)*0.016216;
            fragColor = vec4(c,1.0);
        }
    """.trimIndent()
    val composite = """#version 300 es
        precision highp float;
        in vec2 uv;
        uniform sampler2D uScene;
        uniform sampler2D uBloom;
        uniform float uBloomStrength;
        uniform float uExposure;
        out vec4 fragColor;
        void main() {
            vec3 linear = max(texture(uScene,uv).rgb+
                texture(uBloom,uv).rgb*clamp(uBloomStrength,0.0,2.0),vec3(0.0));
            vec3 mapped = clamp(1.0-exp(-linear*clamp(uExposure,0.01,8.0)),0.0,1.0);
            // The sRGB transfer curve is only defined on 0..1; an unclamped mapped value fed to
            // pow() would be NaN for the negative base below the linear toe.
            vec3 safe = max(mapped,vec3(0.0));
            vec3 srgb = mix(12.92*safe,1.055*pow(safe,vec3(1.0/2.4))-0.055,
                step(vec3(0.0031308),safe));
            fragColor = vec4(clamp(srgb,0.0,1.0),1.0);
        }
    """.trimIndent()
}
