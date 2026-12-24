package com.codephrex.chirp.orb

import android.opengl.GLES30 as GL

/** GL-thread-owned linear render target. Create a fresh instance after context loss. */
internal class HdrTarget {
    enum class Format(val internalFormat: Int, val label: String) {
        HDR(GL.GL_RGBA16F, "HDR RGBA16F"),
        LDR(GL.GL_RGBA8, "LDR RGBA8")
    }

    private val framebuffer = IntArray(1)
    private val texture = IntArray(1)
    private val depth = IntArray(1)
    val colorTexture: Int get() = texture[0]
    var width = 0
        private set
    var height = 0
        private set

    fun allocate(w: Int, h: Int, format: Format = Format.HDR, withDepth: Boolean = true): Boolean {
        release()
        if (w <= 0 || h <= 0) return false
        val limit = IntArray(1)
        GL.glGetIntegerv(GL.GL_MAX_TEXTURE_SIZE, limit, 0)
        if (w > limit[0] || h > limit[0]) return false
        if (withDepth) {
            GL.glGetIntegerv(GL.GL_MAX_RENDERBUFFER_SIZE, limit, 0)
            if (w > limit[0] || h > limit[0]) return false
        }
        try {
            GL.glGenFramebuffers(1, framebuffer, 0)
            GL.glGenTextures(1, texture, 0)
            if (withDepth) GL.glGenRenderbuffers(1, depth, 0)
            if (framebuffer[0] == 0 || texture[0] == 0 || (withDepth && depth[0] == 0)) return false
            GL.glBindTexture(GL.GL_TEXTURE_2D, texture[0])
            GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, format.internalFormat, w, h)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, framebuffer[0])
            GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, texture[0], 0)
            if (withDepth) {
                GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, depth[0])
                GL.glRenderbufferStorage(GL.GL_RENDERBUFFER, GL.GL_DEPTH_COMPONENT16, w, h)
                GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_RENDERBUFFER, depth[0])
            }
            if (GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) != GL.GL_FRAMEBUFFER_COMPLETE) return false
            if (GL.glGetError() != GL.GL_NO_ERROR) return false
            width = w
            height = h
            return true
        } finally {
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
            GL.glBindTexture(GL.GL_TEXTURE_2D, 0)
            GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, 0)
            if (width == 0) {
                release()
                // Unsupported formats may set more than one GL error. Do not poison the LDR retry.
                for (i in 0 until 16) { if (GL.glGetError() == GL.GL_NO_ERROR) break }
            }
        }
    }

    fun bind(): Boolean {
        if (width == 0) return false
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, framebuffer[0])
        GL.glViewport(0, 0, width, height)
        return true
    }

    fun release() {
        if (framebuffer[0] != 0) GL.glDeleteFramebuffers(1, framebuffer, 0)
        if (texture[0] != 0) GL.glDeleteTextures(1, texture, 0)
        if (depth[0] != 0) GL.glDeleteRenderbuffers(1, depth, 0)
        framebuffer.fill(0)
        texture.fill(0)
        depth.fill(0)
        width = 0
        height = 0
    }
}
