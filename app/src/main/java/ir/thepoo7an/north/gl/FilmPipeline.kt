package ir.thepoo7an.north.gl

import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.Matrix
import ir.thepoo7an.north.effects.EffectLayer
import ir.thepoo7an.north.effects.EffectType
import ir.thepoo7an.north.effects.Luts

/**
 * Multi-pass renderer: every enabled layer is its own pass, ping-ponging between two
 * offscreen textures, so the order of layers changes the result (grain before or after
 * fade, halation before or after contrast...). Must be created and used on one GL thread.
 */
class FilmPipeline {
    private val programOes = FilmRenderer.link(FilmShader.VERTEX, FilmShader.fragment(external = true))
    private val program2d = FilmRenderer.link(FilmShader.VERTEX, FilmShader.fragment(external = false))
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val quad = FilmRenderer.floatBuf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val uv = FilmRenderer.floatBuf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
    private val start = System.nanoTime()

    private val lutTextures = mutableMapOf<String, Pair<Int, Int>>() // id -> (texture, size)
    private var emptyLut = 0

    private val tex = IntArray(2)
    private val fbo = IntArray(2)
    private var w = 0; private var h = 0

    /**
     * Draws [input] through [layers] into [target] (0 = the current window surface).
     * [external] = [input] is a camera OES texture sampled with [texMatrix].
     */
    fun render(input: Int, external: Boolean, texMatrix: FloatArray, width: Int, height: Int,
               layers: List<EffectLayer>, target: Int) {
        ensureTargets(width, height)
        // Pass 0 copies the input upright (camera texMatrix applied), so geometric effects see real image space.
        val passes = listOf<EffectLayer?>(null) + layers.filter { it.enabled }
        passes.forEachIndexed { i, layer ->
            val first = i == 0
            val last = i == passes.lastIndex
            val src = if (first) input else tex[(i - 1) % 2]
            val dst = if (last) target else fbo[i % 2]
            val program = if (first && external) programOes else program2d
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst)
            GLES30.glViewport(0, 0, width, height)
            GLES30.glUseProgram(program)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(if (first && external) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GLES30.GL_TEXTURE_2D, src)
            fun loc(n: String) = GLES30.glGetUniformLocation(program, n)
            GLES30.glUniform1i(loc("uTex"), 0)
            GLES30.glUniformMatrix4fv(loc("uTexMatrix"), 1, false, if (first) texMatrix else identity, 0)
            GLES30.glUniform2f(loc("uTexel"), 1f / width, 1f / height)
            GLES30.glUniform1f(loc("uScale"), maxOf(width, height) / FilmRenderer.REF_SIZE)
            GLES30.glUniform1f(loc("uTime"), ((System.nanoTime() - start) / 1e9f) + i * 0.37f)
            val lut = layer?.takeIf { it.type == EffectType.Color }?.lut?.let(::lutTexture)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lut?.first ?: emptyLutTexture())
            GLES30.glUniform1i(loc("uLutTex"), 1)
            GLES30.glUniform1f(loc("uLutSize"), (lut?.second ?: 2).toFloat())
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            val kind = if (layer == null || (layer.type == EffectType.Color && lut == null)) 0 else layer.type.ordinal
            GLES30.glUniform1i(loc("uKind"), kind)
            val p = FloatArray(6) { k -> layer?.let { l -> l.type.params.getOrNull(k)?.let { l.value(k).coerceIn(it.min, it.max) } } ?: 0f }
            GLES30.glUniform1fv(loc("uP"), 6, p, 0)
            attr(program, "aPos", quad); attr(program, "aTex", uv)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
    }

    private fun lutTexture(id: String): Pair<Int, Int>? = lutTextures[id] ?: Luts.get(id)?.let { l ->
        upload3d(l.size, l.toRgba8()).let { (it to l.size) }.also { lutTextures[id] = it }
    }

    private fun emptyLutTexture(): Int {
        if (emptyLut == 0) emptyLut = upload3d(2, java.nio.ByteBuffer.allocateDirect(2 * 2 * 2 * 4))
        return emptyLut
    }

    private fun upload3d(size: Int, data: java.nio.ByteBuffer): Int {
        val ids = IntArray(1); GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        for (w in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_TEXTURE_WRAP_R))
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, w, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGBA8, size, size, size, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, data)
        return ids[0]
    }

    fun release() {
        lutTextures.values.forEach { GLES30.glDeleteTextures(1, intArrayOf(it.first), 0) }; lutTextures.clear()
        if (emptyLut != 0) { GLES30.glDeleteTextures(1, intArrayOf(emptyLut), 0); emptyLut = 0 }
        if (w != 0) { GLES30.glDeleteFramebuffers(2, fbo, 0); GLES30.glDeleteTextures(2, tex, 0) }
        GLES30.glDeleteProgram(programOes); GLES30.glDeleteProgram(program2d)
        w = 0; h = 0
    }

    private fun ensureTargets(width: Int, height: Int) {
        if (width == w && height == h) return
        if (w != 0) { GLES30.glDeleteFramebuffers(2, fbo, 0); GLES30.glDeleteTextures(2, tex, 0) }
        GLES30.glGenTextures(2, tex, 0); GLES30.glGenFramebuffers(2, fbo, 0)
        for (i in 0..1) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[i])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, width, height, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[i])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[i], 0)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        w = width; h = height
    }

    private fun attr(program: Int, n: String, b: java.nio.FloatBuffer) {
        val l = GLES30.glGetAttribLocation(program, n)
        GLES30.glEnableVertexAttribArray(l)
        GLES30.glVertexAttribPointer(l, 2, GLES30.GL_FLOAT, false, 0, b)
    }
}
