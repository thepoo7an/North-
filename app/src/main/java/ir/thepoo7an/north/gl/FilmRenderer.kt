package ir.thepoo7an.north.gl

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.view.Surface
import ir.thepoo7an.north.effects.EffectLayer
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

    @Volatile var layers: List<EffectLayer> = emptyList()

    /** Mirrors horizontally for the selfie preview. Set on the GL thread via [setMirror]. */
    @Volatile private var mirror = false
    /**
     * Clockwise turn from the sensor buffer to the screen. A SurfaceTexture is not a View, so
     * CameraX does not rotate anything for us: without this the preview is landscape.
     */
    @Volatile private var rotationDegrees = 0
    /** Input and view aspect ratios, used to fit rather than stretch the frame. */
    @Volatile private var sourceAspect = 0f
    @Volatile private var viewAspect = 0f
    private var pipeline: FilmPipeline? = null

    private var texId = 0
    private lateinit var surfaceTexture: SurfaceTexture
    private val texMatrix = FloatArray(16)
    private var width = 1; private var height = 1

    fun setMirror(value: Boolean) {
        mirror = value
        view.requestRender()
    }

    /** [degrees] is a clockwise turn; [bufferAspect] = input w/h, [viewAspect] = frame w/h. */
    fun setOrientation(degrees: Int, bufferAspect: Float, viewAspect: Float) {
        rotationDegrees = degrees
        sourceAspect = bufferAspect
        this.viewAspect = viewAspect
        view.requestRender()
    }


    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        pipeline = FilmPipeline()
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
        pipeline?.render(texId, true, texMatrix, width, height, layers, target = 0,
            mirror = mirror, rotationDegrees = rotationDegrees,
            sourceAspect = sourceAspect, viewAspect = viewAspect)
    }

    fun release() { pipeline?.release(); if (::surfaceTexture.isInitialized) surfaceTexture.release() }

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
