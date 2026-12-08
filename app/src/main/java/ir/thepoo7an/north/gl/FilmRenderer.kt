package ir.thepoo7an.north.gl

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.view.Surface
import ir.thepoo7an.north.effects.EffectType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Draws the camera's external OES texture through [FilmShader] every frame.
 * [onSurfaceReady] hands CameraX a Surface backed by our SurfaceTexture.
 */
class FilmRenderer(
    private val view: GLSurfaceView,
    private val onSurfaceReady: (SurfaceTexture) -> Unit,
) : GLSurfaceView.Renderer {

    @Volatile var values: Map<EffectType, Float> = EffectType.entries.associateWith { it.neutral }

    private var program = 0
    private var texId = 0
    private lateinit var surfaceTexture: SurfaceTexture
    private val texMatrix = FloatArray(16)
    private var width = 1; private var height = 1
    private val start = System.nanoTime()

    private val quad = floatBuf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val uv = floatBuf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = link(FilmShader.VERTEX, FilmShader.fragment(external = true))
        val ids = IntArray(1); GLES30.glGenTextures(1, ids, 0); texId = ids[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        surfaceTexture = SurfaceTexture(texId).apply { setOnFrameAvailableListener { view.requestRender() } }
        onSurfaceReady(surfaceTexture)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w; height = h; GLES30.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        surfaceTexture.updateTexImage()
        surfaceTexture.getTransformMatrix(texMatrix)
        GLES30.glUseProgram(program)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES30.glUniform1i(loc("uTex"), 0)
        GLES30.glUniformMatrix4fv(loc("uTexMatrix"), 1, false, texMatrix, 0)
        GLES30.glUniform2f(loc("uTexel"), 1f / width, 1f / height)
        GLES30.glUniform1f(loc("uScale"), maxOf(width, height) / REF_SIZE)
        GLES30.glUniform1f(loc("uTime"), (System.nanoTime() - start) / 1e9f)
        values.forEach { (t, v) -> GLES30.glUniform1f(loc("u" + t.name), v) }
        attr("aPos", quad); attr("aTex", uv)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    fun release() { if (::surfaceTexture.isInitialized) surfaceTexture.release() }

    private fun loc(n: String) = GLES30.glGetUniformLocation(program, n)
    private fun attr(n: String, b: java.nio.FloatBuffer) {
        val l = GLES30.glGetAttribLocation(program, n)
        GLES30.glEnableVertexAttribArray(l)
        GLES30.glVertexAttribPointer(l, 2, GLES30.GL_FLOAT, false, 0, b)
    }

    companion object {
        const val REF_SIZE = 1600f
        fun floatBuf(vararg f: Float) = ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(f); position(0) }

        private fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type); GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "Shader: " + GLES30.glGetShaderInfoLog(s) }
            return s
        }
        fun link(vs: String, fs: String): Int {
            val p = GLES30.glCreateProgram()
            GLES30.glAttachShader(p, compile(GLES30.GL_VERTEX_SHADER, vs))
            GLES30.glAttachShader(p, compile(GLES30.GL_FRAGMENT_SHADER, fs))
            GLES30.glLinkProgram(p); return p
        }
    }
}

/** Wraps a SurfaceTexture as a Surface sized for the camera stream. */
fun SurfaceTexture.asSurface(w: Int, h: Int): Surface { setDefaultBufferSize(w, h); return Surface(this) }
