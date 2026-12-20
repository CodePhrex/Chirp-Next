package com.codephrex.chirp.orb

import android.opengl.GLES30 as GL
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** GL-thread owned renderer; a new context recreates all GPU objects. */
internal class LiquidRenderer(private val onFailure: (String) -> Unit) : GLSurfaceView.Renderer {
    companion object {
        /** Luminance above which the bloom extraction starts to contribute. */
        const val BLOOM_THRESHOLD = 0.72f
        /** Bloom add-on weight in the composite. */
        const val BLOOM_STRENGTH = 0.9f
        /** Exposure fed to the composite tone map. */
        const val BLOOM_EXPOSURE = 1.25f
    }

    data class Audio(val amplitude: Float = 0f, val low: Float = 0f,
                     val mid: Float = 0f, val high: Float = 0f)
    data class Diagnostics(val gpu: String = "Initializing", val fps: Float = 0f)
    @Volatile var diagnostics = Diagnostics()
        private set
    private var sampleStart = 0L
    private var sampleFrames = 0
    data class TouchOrigin(val x: Float, val y: Float, val started: Long)
    @Volatile var touchOrigin = TouchOrigin(0f, 0f, 0L)
    @Volatile var touching = false
    private var touchEnergy = 0f
    @Volatile var audio = Audio()
    @Volatile var state = OrbState.IDLE
    private var eyeDistance = 4.5f
    private var program = 0
    private var haloProgram = 0
    private var haloAspect = 1f
    private var haloGeometryLocation = -1
    private var haloColorLocation = -1
    // Offscreen targets: the orb renders into a linear RGBA8 scene, the bloom chain into a
    // quarter-resolution pair, and the composite pass writes the screen.
    private var sceneFbo = 0
    private var sceneTexture = 0
    private var bloomFbo = IntArray(2)
    private var bloomTexture = IntArray(2)
    private var bloomProgram = 0
    private var extractLocation = -1
    private var blurLocation = -1
    private var compositeProgram = 0
    private var compositeSceneLocation = -1
    private var compositeBloomLocation = -1
    private var compositeStrengthLocation = -1
    private var compositeExposureLocation = -1
    private var extractThresholdLocation = -1
    private var blurSourceLocation = -1
    private var bloomWidth = 1
    private var bloomHeight = 1
    private var viewWidth = 1
    private var viewHeight = 1
    private val buffers = IntArray(2)
    private val vao = IntArray(1)
    private val emptyVao = IntArray(1)
    private var count = 0
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val mvp = FloatArray(16)
    private var lastFrame = 0L
    private var animationTime = 0f
    private var activity = 0.65f
    private var amplitude = 0f
    private val uniforms = HashMap<String, Int>()

    private fun shader(type: Int, source: String): Int {
        val id = GL.glCreateShader(type)
        check(id != 0) { "Shader allocation failed" }
        GL.glShaderSource(id, source)
        GL.glCompileShader(id)
        val status = IntArray(1)
        GL.glGetShaderiv(id, GL.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GL.glGetShaderInfoLog(id)
            GL.glDeleteShader(id)
            error("Shader compilation: $log")
        }
        return id
    }

    /** Compile and link a fullscreen post-processing program. */
    private fun link(vertexSource: String, fragmentSource: String): Int {
        val v = shader(GL.GL_VERTEX_SHADER, vertexSource)
        var f = 0
        try {
            f = shader(GL.GL_FRAGMENT_SHADER, fragmentSource)
            val program = GL.glCreateProgram()
            check(program != 0)
            GL.glAttachShader(program, v)
            GL.glAttachShader(program, f)
            GL.glLinkProgram(program)
            val status = IntArray(1)
            GL.glGetProgramiv(program, GL.GL_LINK_STATUS, status, 0)
            check(status[0] != 0) { GL.glGetProgramInfoLog(program) }
            return program
        } finally {
            GL.glDeleteShader(v)
            if (f != 0) GL.glDeleteShader(f)
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = 0
        haloProgram = 0
        bloomProgram = 0
        compositeProgram = 0
        buffers.fill(0)
        vao.fill(0)
        emptyVao.fill(0)
        releaseTargets()
        uniforms.clear()
        var vertex = 0
        var fragment = 0
        try {
            vertex = shader(GL.GL_VERTEX_SHADER, LiquidShaders.vertex)
            fragment = shader(GL.GL_FRAGMENT_SHADER, LiquidShaders.fragment)
            program = GL.glCreateProgram()
            check(program != 0)
            GL.glAttachShader(program, vertex)
            GL.glAttachShader(program, fragment)
            GL.glLinkProgram(program)
            val status = IntArray(1)
            GL.glGetProgramiv(program, GL.GL_LINK_STATUS, status, 0)
            check(status[0] != 0) { GL.glGetProgramInfoLog(program) }
            for (name in listOf("uMvp", "uTime", "uAmplitude", "uBands", "uEye", "uTint", "uStateColor", "uActivity", "uTouchRipple")) {
                uniforms[name] = GL.glGetUniformLocation(program, name).also { check(it >= 0) }
            }
            val hv = shader(GL.GL_VERTEX_SHADER, """#version 300 es
                out vec2 uv;
                void main() {
                    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                    uv = p*2.0-1.0;
                    gl_Position = vec4(uv,0.0,1.0);
                }""")
            var hf = 0
            try {
                hf = shader(GL.GL_FRAGMENT_SHADER, """#version 300 es
                    precision highp float;
                    in vec2 uv;
                    uniform vec4 uHalo;
                    uniform vec2 uGeometry;
                    out vec4 fragColor;
                    void main() {
                        float d = length(vec2(uv.x*uGeometry.x,uv.y));
                        float edge = max(0.0,d-uGeometry.y);
                        float glow = exp(-edge*18.0)*smoothstep(uGeometry.y*0.7,uGeometry.y,d);
                        fragColor = vec4(uHalo.rgb*glow*uHalo.a,1.0);
                    }""")
                haloProgram = GL.glCreateProgram()
                GL.glAttachShader(haloProgram,hv)
                GL.glAttachShader(haloProgram,hf)
                GL.glLinkProgram(haloProgram)
                GL.glGetProgramiv(haloProgram,GL.GL_LINK_STATUS,status,0)
                check(status[0] != 0) { GL.glGetProgramInfoLog(haloProgram) }
                haloGeometryLocation = GL.glGetUniformLocation(haloProgram,"uGeometry")
                haloColorLocation = GL.glGetUniformLocation(haloProgram,"uHalo")
                check(haloGeometryLocation >= 0 && haloColorLocation >= 0)
            } finally {
                GL.glDeleteShader(hv)
                if (hf != 0) GL.glDeleteShader(hf)
            }
            bloomProgram = link(BloomShaders.vertex, BloomShaders.extract)
            blurLocation = GL.glGetUniformLocation(bloomProgram, "uTexelDirection").also { check(it >= 0) }
            extractLocation = GL.glGetUniformLocation(bloomProgram, "uScene").also { check(it >= 0) }
            extractThresholdLocation = GL.glGetUniformLocation(bloomProgram, "uThreshold").also { check(it >= 0) }
            blurSourceLocation = GL.glGetUniformLocation(bloomProgram, "uSource").also { check(it >= 0) }
            compositeProgram = link(BloomShaders.vertex, BloomShaders.composite)
            compositeSceneLocation = GL.glGetUniformLocation(compositeProgram, "uScene").also { check(it >= 0) }
            compositeBloomLocation = GL.glGetUniformLocation(compositeProgram, "uBloom").also { check(it >= 0) }
            compositeStrengthLocation = GL.glGetUniformLocation(compositeProgram, "uBloomStrength").also { check(it >= 0) }
            compositeExposureLocation = GL.glGetUniformLocation(compositeProgram, "uExposure").also { check(it >= 0) }
            val mesh = LiquidMesh.sphere()
            count = mesh.indices.size
            val vertices = ByteBuffer.allocateDirect(mesh.positions.size * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer()
            vertices.put(mesh.positions).position(0)
            val indices = ByteBuffer.allocateDirect(count * 2)
                .order(ByteOrder.nativeOrder()).asShortBuffer()
            indices.put(mesh.indices).position(0)
            GL.glGenVertexArrays(1, vao, 0)
            GL.glGenVertexArrays(1, emptyVao, 0)
            check(vao[0] != 0 && emptyVao[0] != 0) { "Vertex array allocation failed" }
            GL.glGenBuffers(2, buffers, 0)
            GL.glBindVertexArray(vao[0])
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buffers[0])
            GL.glBufferData(GL.GL_ARRAY_BUFFER, mesh.positions.size * 4, vertices, GL.GL_STATIC_DRAW)
            GL.glEnableVertexAttribArray(0)
            GL.glVertexAttribPointer(0, 3, GL.GL_FLOAT, false, 12, 0)
            GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
            GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, count * 2, indices, GL.GL_STATIC_DRAW)
            GL.glBindVertexArray(0)
            GL.glEnable(GL.GL_DEPTH_TEST)
            GL.glClearColor(0.008f, 0.027f, 0.067f, 1f)
            check(GL.glGetError() == GL.GL_NO_ERROR) { "GPU initialization failed" }
            lastFrame = System.nanoTime()
            animationTime = 0f
            sampleStart = System.nanoTime()
            sampleFrames = 0
            diagnostics = Diagnostics(GL.glGetString(GL.GL_RENDERER) ?: "Unknown GPU")
        } catch (e: Exception) {
            release()
            onFailure(e.message ?: "Renderer initialization failed")
        } finally {
            if (vertex != 0) GL.glDeleteShader(vertex)
            if (fragment != 0) GL.glDeleteShader(fragment)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GL.glViewport(0, 0, width, height)
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        createTargets(viewWidth, viewHeight)
        val aspect = width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1)
        haloAspect = aspect
        val scale = maxOf(1f, 1f / aspect)
        Matrix.perspectiveM(projection, 0, 40f, aspect, 0.1f, 30f)
        eyeDistance = 4.5f * scale
        Matrix.setLookAtM(view, 0, 0f, 0f, eyeDistance, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(mvp, 0, projection, 0, view, 0)
    }

    /**
     * Scene target at view resolution (linear colour, RGBA8) and a quarter-resolution pair for
     * the separable bloom blur. Released and recreated on every surface change.
     */
    private fun createTargets(width: Int, height: Int) {
        releaseTargets()
        sceneTexture = createTexture(width, height)
        sceneFbo = createFramebuffer(sceneTexture)
        bloomWidth = (width / 4).coerceAtLeast(1)
        bloomHeight = (height / 4).coerceAtLeast(1)
        for (i in 0 until 2) {
            bloomTexture[i] = createTexture(bloomWidth, bloomHeight)
            bloomFbo[i] = createFramebuffer(bloomTexture[i])
        }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
    }

    private fun createTexture(width: Int, height: Int): Int {
        val ids = IntArray(1)
        GL.glGenTextures(1, ids, 0)
        check(ids[0] != 0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, ids[0])
        GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA8, width, height, 0,
            GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
        GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
        GL.glBindTexture(GL.GL_TEXTURE_2D, 0)
        return ids[0]
    }

    private fun createFramebuffer(texture: Int): Int {
        val ids = IntArray(1)
        GL.glGenFramebuffers(1, ids, 0)
        check(ids[0] != 0)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, ids[0])
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0,
            GL.GL_TEXTURE_2D, texture, 0)
        check(GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE) {
            "Framebuffer incomplete"
        }
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        return ids[0]
    }

    private fun releaseTargets() {
        if (sceneFbo != 0) GL.glDeleteFramebuffers(1, intArrayOf(sceneFbo), 0)
        if (sceneTexture != 0) GL.glDeleteTextures(1, intArrayOf(sceneTexture), 0)
        if (bloomFbo[0] != 0) GL.glDeleteFramebuffers(2, bloomFbo, 0)
        if (bloomTexture[0] != 0) GL.glDeleteTextures(2, bloomTexture, 0)
        sceneFbo = 0
        sceneTexture = 0
        bloomFbo.fill(0)
        bloomTexture.fill(0)
    }

    private fun normalized(value: Float) = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
    override fun onDrawFrame(gl: GL10?) {
        if (program == 0 || sceneFbo == 0) return
        // Everything the orb draws lands in a linear offscreen target; the last pass maps it
        // to the screen through bloom and the sRGB transfer curve.
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, sceneFbo)
        GL.glViewport(0, 0, viewWidth, viewHeight)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        val frame = audio
        val now = System.nanoTime()
        val dt = ((now - lastFrame) / 1e9).toFloat().coerceIn(0f, 0.1f)
        lastFrame = now
        val blend = 1f - kotlin.math.exp(-dt * 12f)
        touchEnergy += ((if (touching) 0.45f else 0f) - touchEnergy) * blend
        amplitude += (maxOf(normalized(frame.amplitude), touchEnergy) - amplitude) * blend
        animationTime += dt
        GL.glUseProgram(program)
        GL.glUniformMatrix4fv(uniforms.getValue("uMvp"), 1, false, mvp, 0)
        GL.glUniform1f(uniforms.getValue("uTime"), animationTime)
        GL.glUniform1f(uniforms.getValue("uAmplitude"), amplitude)
        GL.glUniform3f(uniforms.getValue("uBands"), normalized(frame.low), normalized(frame.mid), normalized(frame.high))
        GL.glUniform3f(uniforms.getValue("uEye"), 0f, 0f, eyeDistance)
        GL.glUniform3f(uniforms.getValue("uTint"), 0f, 0.42f, 1f)
        val current = state
        val rgb = when(current) {
            OrbState.IDLE -> 0x006CFF
            OrbState.TRANSMITTING -> 0x00D9FF
            OrbState.RECEIVING -> 0x9BDFFF
            OrbState.CONNECTED -> 0x22C55E
            OrbState.TRANSITION -> 0x8B5CF6
            OrbState.BUSY -> 0xF59E0B
            OrbState.DND -> 0x9333EA
            OrbState.OFFLINE -> 0x64748B
            OrbState.ERROR -> 0xEF4444
        }
        GL.glUniform3f(uniforms.getValue("uStateColor"), (rgb shr 16 and 255)/255f, (rgb shr 8 and 255)/255f, (rgb and 255)/255f)
        val targetActivity = when(current) {
            OrbState.OFFLINE -> 0.05f
            OrbState.DND -> 0.25f
            OrbState.TRANSMITTING, OrbState.RECEIVING -> 1f
            else -> 0.65f
        }
        activity += (targetActivity - activity) * blend
        GL.glUniform1f(uniforms.getValue("uActivity"), activity)
        val origin = touchOrigin
        val age = if (origin.started == 0L) 10f else ((now-origin.started)/1e9).toFloat().coerceIn(0f,10f)
        GL.glUniform3f(uniforms.getValue("uTouchRipple"), origin.x, origin.y, age)
        GL.glBindVertexArray(vao[0])
        GL.glDrawElements(GL.GL_TRIANGLES, count, GL.GL_UNSIGNED_SHORT, 0)
        GL.glBindVertexArray(0)
        // Additive analytic halo outside the sphere; not HDR bloom.
        GL.glDisable(GL.GL_DEPTH_TEST)
        GL.glEnable(GL.GL_BLEND)
        GL.glBlendFunc(GL.GL_ONE, GL.GL_ONE)
        GL.glUseProgram(haloProgram)
        val radius = 1f / (kotlin.math.sqrt(eyeDistance*eyeDistance-1f)*0.36397023f)
        GL.glUniform2f(haloGeometryLocation,haloAspect,radius)
        GL.glUniform4f(haloColorLocation,(rgb shr 16 and 255)/255f,(rgb shr 8 and 255)/255f,(rgb and 255)/255f,activity*(0.08f+0.24f*amplitude))
        GL.glBindVertexArray(emptyVao[0])
        GL.glDrawArrays(GL.GL_TRIANGLES,0,3)
        GL.glBindVertexArray(0)
        GL.glDisable(GL.GL_BLEND)
        GL.glEnable(GL.GL_DEPTH_TEST)
        drawPostProcess()
        sampleFrames++
        val elapsed = System.nanoTime() - sampleStart
        if (elapsed >= 1_000_000_000L) {
            diagnostics = diagnostics.copy(fps = (sampleFrames * 1e9 / elapsed).toFloat())
            sampleFrames = 0
            sampleStart = System.nanoTime()
        }
    }

    /**
     * Extract bright areas at quarter resolution, blur them in two separable passes, then
     * composite scene + bloom with the sRGB transfer curve. Binds framebuffer 0 at the end.
     */
    private fun drawPostProcess() {
        GL.glDisable(GL.GL_DEPTH_TEST)
        GL.glDisable(GL.GL_BLEND)
        GL.glBindVertexArray(emptyVao[0])

        // Extract: scene -> bloom[0].
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, bloomFbo[0])
        GL.glViewport(0, 0, bloomWidth, bloomHeight)
        GL.glUseProgram(bloomProgram)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, sceneTexture)
        GL.glUniform1i(extractLocation, 0)
        GL.glUniform1f(extractThresholdLocation, BLOOM_THRESHOLD)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)

        // Blur horizontally: bloom[0] -> bloom[1].
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, bloomFbo[1])
        GL.glBindTexture(GL.GL_TEXTURE_2D, bloomTexture[0])
        GL.glUniform1i(blurSourceLocation, 0)
        GL.glUniform2f(blurLocation, 1f / bloomWidth, 0f)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)

        // Blur vertically: bloom[1] -> bloom[0].
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, bloomFbo[0])
        GL.glBindTexture(GL.GL_TEXTURE_2D, bloomTexture[1])
        GL.glUniform2f(blurLocation, 0f, 1f / bloomHeight)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)

        // Composite: scene + bloom -> screen.
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        GL.glViewport(0, 0, viewWidth, viewHeight)
        GL.glUseProgram(compositeProgram)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, sceneTexture)
        GL.glUniform1i(compositeSceneLocation, 0)
        GL.glActiveTexture(GL.GL_TEXTURE1)
        GL.glBindTexture(GL.GL_TEXTURE_2D, bloomTexture[0])
        GL.glUniform1i(compositeBloomLocation, 1)
        GL.glUniform1f(compositeStrengthLocation, BLOOM_STRENGTH)
        GL.glUniform1f(compositeExposureLocation, BLOOM_EXPOSURE)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)

        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(GL.GL_TEXTURE_2D, 0)
        GL.glBindVertexArray(0)
        GL.glEnable(GL.GL_DEPTH_TEST)
    }

    /** Call only on the GL thread with the owning context current. */
    fun release() {
        if (program != 0) GL.glDeleteProgram(program)
        if (haloProgram != 0) GL.glDeleteProgram(haloProgram)
        if (bloomProgram != 0) GL.glDeleteProgram(bloomProgram)
        if (compositeProgram != 0) GL.glDeleteProgram(compositeProgram)
        releaseTargets()
        GL.glDeleteBuffers(2, buffers, 0)
        GL.glDeleteVertexArrays(1, vao, 0)
        GL.glDeleteVertexArrays(1, emptyVao, 0)
        program = 0
        buffers.fill(0)
        vao.fill(0)
        emptyVao.fill(0)
    }
}
