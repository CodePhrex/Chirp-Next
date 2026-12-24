package com.codephrex.chirp.orb

/** GLES 3 shader sources. Audio inputs are normalized by the future capture pipeline. */
internal object LiquidShaders {
    val vertex = """
        #version 300 es
        precision highp float;
        layout(location=0) in vec3 aPosition;
        uniform mat4 uMvp;
        uniform float uTime;
        uniform float uAmplitude;
        uniform vec3 uBands;
        uniform float uActivity;
        out vec3 vSurface;
        float radius(vec3 p) {
            float a = clamp(uAmplitude, 0.0, 1.0);
            vec3 bands = clamp(uBands, 0.0, 1.0);
            return 1.0 + uActivity*(0.008*sin(2.0*uTime) + 0.025*a + 0.005*(bands.x+bands.y+bands.z));
        }
        void main() {
            vSurface = aPosition * radius(aPosition);
            gl_Position = uMvp * vec4(vSurface, 1.0);
        }
    """.trimIndent()
    val fragment = """
        #version 300 es
        precision highp float;
        in vec3 vSurface;
        uniform vec3 uEye;
        uniform vec3 uTint;
        uniform vec3 uStateColor;
        uniform float uTime;
        uniform float uAmplitude;
        uniform vec3 uBands;
        uniform float uActivity;
        uniform vec3 uTouchRipple;
        out vec4 fragColor;
        // Analytic studio environment, not a captured HDR environment map.
        vec3 environment(vec3 d) {
            d = normalize(d);
            float key = pow(max(0.0, dot(d, normalize(vec3(-0.45,0.65,0.65)))), 12.0);
            // GLSL pow is undefined for a negative base; d.x+0.38 is negative over most of the sphere.
            float stripOffset = d.x+0.38;
            float strip = exp(-36.0*stripOffset*stripOffset)*smoothstep(-0.15,0.65,d.y);
            float fill = pow(max(0.0, dot(d, normalize(vec3(0.8,-0.35,0.45)))), 8.0);
            return vec3(0.015,0.045,0.11) + vec3(2.4,3.2,4.0)*key
                + vec3(0.65,1.5,2.2)*strip + vec3(0.05,0.65,1.8)*fill;
        }
        void main() {
            // #12 optics base with main's surface-local glow, caustics and touch ripple, plus the
            // CH-019 correctness fixes: a degenerate derivative normal cannot become NaN, entry
            // total internal reflection is handled, and the gamma input is clamped.
            vec3 n = normalize(cross(dFdx(vSurface), dFdy(vSurface)));
            if (dot(n,n)<0.5) n = normalize(vSurface);
            if (dot(n,vSurface)<0.0) n = -n;
            vec3 v = normalize(uEye-vSurface);
            float nv = clamp(dot(n,v),0.0,1.0);
            float f = 0.0204+0.9796*pow(1.0-nv,5.0);
            vec3 ray = refract(-v,n,1.0/1.333);
            if (dot(ray,ray)<0.001) ray = reflect(-v,n);
            // Approximate exit surface with a sphere of the local radius; the deformed mesh is not
            // ray traced, so the exit point is approximate near the limb.
            float surfaceRadius = length(vSurface);
            float travel = max(0.0,-2.0*surfaceRadius*dot(normalize(vSurface),ray));
            vec3 exitNormal = normalize(vSurface+travel*ray);
            vec3 exitRay = refract(ray,-exitNormal,1.333);
            if (dot(exitRay,exitRay)<0.001) exitRay = reflect(ray,exitNormal);
            vec3 absorption = exp(-vec3(1.15,0.32,0.09)*travel);
            vec3 transmitted = environment(exitRay)*absorption;
            vec3 reflected = environment(reflect(-v,n));

            vec3 p = normalize(vSurface);
            float t = uTime;
            float wave = sin(9.0*p.y+4.0*sin(5.0*p.x+t)-t*2.0);
            float ripple = sin(18.0*p.z+6.0*p.x-t*3.0);
            float energy = clamp(uAmplitude+dot(uBands,vec3(0.2)),0.0,1.0);
            float filament = pow(0.5+0.5*sin(wave*3.0+ripple),6.0);
            vec3 color = mix(transmitted*0.7+uTint*(0.12+0.35*filament*uActivity), reflected, f);
            color += uStateColor*(0.12+0.65*f)*(0.35+0.65*uActivity);
            color += uTint*filament*energy*0.5*uActivity;
            // Intersecting internal wavefronts approximate focused liquid caustics.
            vec3 q = p + 0.12*uActivity*vec3(wave,ripple,wave*ripple);
            float c1 = sin(15.0*q.x + 8.0*q.y + 0.7*t);
            float c2 = sin(13.0*q.y - 9.0*q.z - 0.9*t);
            float focus = pow(clamp(1.0-abs(c1*c2),0.0,1.0),12.0);
            float interior = smoothstep(0.0,0.6,dot(n,v));
            color += vec3(0.10,0.65,1.0)*focus*interior*uActivity*(0.10+0.35*energy);
            // Broad softbox reflection and narrow polished glass highlight.
            vec3 halfVector = normalize(v + normalize(vec3(-0.55,0.75,0.65)));
            float specular = pow(max(dot(n,halfVector),0.0),72.0);
            color += vec3(0.75,0.90,1.0)*specular*0.65;
            // Surface-local illumination feeds the external bloom pass.
            float edge = 1.0 - clamp(dot(n,v),0.0,1.0);
            float glow = pow(edge,3.0) * (0.18 + 0.55*energy) * uActivity;
            float core = exp(-3.5*dot(p.xy,p.xy));
            color += uStateColor*glow;
            color += uTint*core*(0.06+0.20*energy)*uActivity;
            float distanceToTouch = length(p.xy-uTouchRipple.xy);
            float age = uTouchRipple.z;
            float front = distanceToTouch-age*1.4;
            float pulse = exp(-80.0*front*front)*exp(-2.5*age);
            color += uStateColor*pulse*0.8*uActivity;
            // Keep overbright linear highlights intact for HDR extraction.
            // The composite owns tone mapping and the display transfer curve.
            fragColor = vec4(max(color,vec3(0.0)),1.0);
        }
    """.trimIndent()
}
