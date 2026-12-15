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
        /** Vertical field of view, shared by the projection matrix, the eye distance and the halo. */
        const val VERTICAL_FOV_DEGREES = 40f
        /** Camera distance for a square viewport; widened for portrait so the sphere still fits. */
        const val BASE_EYE_DISTANCE = 4.5f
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

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = 0
        haloProgram = 0
        buffers.fill(0)
        vao.fill(0)
        emptyVao.fill(0)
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
            // Fullscreen triangle without a vertex buffer: positions are derived from gl_VertexID.
            // uv is passed in 0..1 (not -1..1) because it is sampled as a distance field.
            val hv = shader(GL.GL_VERTEX_SHADER, """#version 300 es
                out vec2 uv;
                void main() {
                    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                    uv = p;
                    gl_Position = vec4(p*2.0-1.0,0.0,1.0);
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
                        // Alpha 0: this pass is additive on a composited surface, so writing 1.0
                        // would saturate the destination alpha over the whole viewport.
                        fragColor = vec4(uHalo.rgb*glow*uHalo.a,0.0);
                    }""")
                haloProgram = GL.glCreateProgram()
                check(haloProgram != 0)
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
        val aspect = width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1)
        haloAspect = aspect
        val scale = maxOf(1f, 1f / aspect)
        Matrix.perspectiveM(projection, 0, VERTICAL_FOV_DEGREES, aspect, 0.1f, 30f)
        eyeDistance = BASE_EYE_DISTANCE * scale
        Matrix.setLookAtM(view, 0, 0f, 0f, eyeDistance, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(mvp, 0, projection, 0, view, 0)
    }

    /** Screen radius of the unit sphere at [eyeDistance], in the halo shader's normalised units. */
    private fun haloRadius(): Float {
        val tangent = kotlin.math.tan(Math.toRadians(VERTICAL_FOV_DEGREES / 2.0)).toFloat()
        val distance = kotlin.math.sqrt((eyeDistance * eyeDistance - 1f).coerceAtLeast(1e-4f))
        return (1f / (distance * tangent)).coerceIn(0f, 1f)
    }

    private fun normalized(value: Float) = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
    override fun onDrawFrame(gl: GL10?) {
        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        if (program == 0) return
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
        if (haloProgram != 0) {
            GL.glDisable(GL.GL_DEPTH_TEST)
            GL.glEnable(GL.GL_BLEND)
            // Separate alpha: keep the destination alpha untouched by an additive pass.
            GL.glBlendFuncSeparate(GL.GL_ONE, GL.GL_ONE, GL.GL_ZERO, GL.GL_ONE)
            GL.glUseProgram(haloProgram)
            val radius = haloRadius()
            GL.glUniform2f(haloGeometryLocation, haloAspect, radius)
            GL.glUniform4f(haloColorLocation,(rgb shr 16 and 255)/255f,(rgb shr 8 and 255)/255f,(rgb and 255)/255f,activity*(0.08f+0.24f*amplitude))
            // The halo program needs no attributes; bind the empty VAO rather than the mesh VAO.
            GL.glBindVertexArray(emptyVao[0])
            GL.glDrawArrays(GL.GL_TRIANGLES,0,3)
            GL.glBindVertexArray(0)
            GL.glDisable(GL.GL_BLEND)
            GL.glEnable(GL.GL_DEPTH_TEST)
        }
        sampleFrames++
        val elapsed = System.nanoTime() - sampleStart
        if (elapsed >= 1_000_000_000L) {
            diagnostics = diagnostics.copy(fps = (sampleFrames * 1e9 / elapsed).toFloat())
            sampleFrames = 0
            sampleStart = System.nanoTime()
        }
    }

    /** Call only on the GL thread with the owning context current. */
    fun release() {
        if (program != 0) GL.glDeleteProgram(program)
        if (haloProgram != 0) GL.glDeleteProgram(haloProgram)
        GL.glDeleteBuffers(2, buffers, 0)
        GL.glDeleteVertexArrays(1, vao, 0)
        GL.glDeleteVertexArrays(1, emptyVao, 0)
        program = 0
        haloProgram = 0
        haloGeometryLocation = -1
        haloColorLocation = -1
        buffers.fill(0)
        vao.fill(0)
        emptyVao.fill(0)
    }
}
