package com.codephrex.chirp.orb

import android.opengl.GLES30 as GL

/** GL-thread-owned optional linear HDR render target. Recreate on context loss. */
internal class HdrTarget {
    private val framebuffer = IntArray(1)
    private val texture = IntArray(1)
    private val depth = IntArray(1)
    val colorTexture: Int get() = texture[0]
    var width = 0
        private set
    var height = 0
        private set

    fun allocate(w: Int, h: Int): Boolean {
        release()
        if (w <= 0 || h <= 0) return false
        val limit = IntArray(1)
        GL.glGetIntegerv(GL.GL_MAX_TEXTURE_SIZE, limit, 0)
        if (w > limit[0] || h > limit[0]) return false
        GL.glGetIntegerv(GL.GL_MAX_RENDERBUFFER_SIZE, limit, 0)
        if (w > limit[0] || h > limit[0]) return false
        try {
            GL.glGenFramebuffers(1, framebuffer, 0)
            GL.glGenTextures(1, texture, 0)
            GL.glGenRenderbuffers(1, depth, 0)
            if (framebuffer[0] == 0 || texture[0] == 0 || depth[0] == 0) return false
            GL.glBindTexture(GL.GL_TEXTURE_2D, texture[0])
            GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, GL.GL_RGBA16F, w, h)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_NEAREST)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_NEAREST)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
            GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, depth[0])
            GL.glRenderbufferStorage(GL.GL_RENDERBUFFER, GL.GL_DEPTH_COMPONENT16, w, h)
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, framebuffer[0])
            GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, texture[0], 0)
            GL.glFramebufferRenderbuffer(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_RENDERBUFFER, depth[0])
            if (GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) != GL.GL_FRAMEBUFFER_COMPLETE) return false
            if (GL.glGetError() != GL.GL_NO_ERROR) return false
            width = w
            height = h
            return true
        } finally {
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
            GL.glBindTexture(GL.GL_TEXTURE_2D, 0)
            GL.glBindRenderbuffer(GL.GL_RENDERBUFFER, 0)
            if (width == 0) release()
        }
    }

    fun bind(): Boolean {
        if (width == 0) return false
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, framebuffer[0])
        GL.glViewport(0, 0, width, height)
        return true
    }

    fun release() {
        GL.glDeleteFramebuffers(1, framebuffer, 0)
        GL.glDeleteTextures(1, texture, 0)
        GL.glDeleteRenderbuffers(1, depth, 0)
        framebuffer.fill(0)
        texture.fill(0)
        depth.fill(0)
        width = 0
        height = 0
    }
}
