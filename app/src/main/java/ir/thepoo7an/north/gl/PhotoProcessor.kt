package ir.thepoo7an.north.gl

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import ir.thepoo7an.north.effects.EffectType
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Renders a captured photo through the same film shader as the preview, off screen
 * (EGL pbuffer + framebuffer), so what you see is what you save.
 * Call from a background thread; it owns its own EGL context.
 */
object PhotoProcessor {

    fun process(src: Bitmap, values: Map<EffectType, Float>): Bitmap {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2); EGL14.eglInitialize(display, ver, 0, ver, 1)
        val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        EGL14.eglChooseConfig(display, intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT */, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE), 0, configs, 0, 1, n, 0)
        val ctx = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        val surface = EGL14.eglCreatePbufferSurface(display, configs[0],
            intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(display, surface, surface, ctx)
        try {
            val max = IntArray(1); GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, max, 0)
            val input = fit(src, max[0])
            val w = input.width; val h = input.height

            val tex = IntArray(2); GLES30.glGenTextures(2, tex, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
            params(); GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, input, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[1])
            params(); GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, w, h, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            val fbo = IntArray(1); GLES30.glGenFramebuffers(1, fbo, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[1], 0)
            GLES30.glViewport(0, 0, w, h)

            val program = FilmRenderer.link(FilmShader.VERTEX, FilmShader.fragment(external = false))
            GLES30.glUseProgram(program)
            fun loc(s: String) = GLES30.glGetUniformLocation(program, s)
            val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
            GLES30.glUniform1i(loc("uTex"), 0)
            GLES30.glUniformMatrix4fv(loc("uTexMatrix"), 1, false, identity, 0)
            GLES30.glUniform2f(loc("uTexel"), 1f / w, 1f / h)
            GLES30.glUniform1f(loc("uScale"), maxOf(w, h) / FilmRenderer.REF_SIZE)
            GLES30.glUniform1f(loc("uTime"), (System.nanoTime() % 1_000_000_000L) / 1e9f)
            values.forEach { (t, v) -> GLES30.glUniform1f(loc("u" + t.name), v) }
            // Bitmap row 0 is the top; uploaded as texture t=0, so draw with flipped v to keep the image upright.
            bind(program, "aPos", FilmRenderer.floatBuf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            bind(program, "aTex", FilmRenderer.floatBuf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

            val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            buf.rewind()
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.copyPixelsFromBuffer(buf)

            GLES30.glDeleteFramebuffers(1, fbo, 0); GLES30.glDeleteTextures(2, tex, 0); GLES30.glDeleteProgram(program)
            if (input !== src) input.recycle()
            return out
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, ctx); EGL14.eglTerminate(display)
        }
    }

    private fun fit(b: Bitmap, max: Int): Bitmap {
        val big = maxOf(b.width, b.height)
        if (big <= max) return b
        val s = max.toFloat() / big
        return Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true)
    }

    private fun params() {
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
    }

    private fun bind(program: Int, name: String, b: java.nio.FloatBuffer) {
        val l = GLES30.glGetAttribLocation(program, name)
        GLES30.glEnableVertexAttribArray(l)
        GLES30.glVertexAttribPointer(l, 2, GLES30.GL_FLOAT, false, 0, b)
    }
}
