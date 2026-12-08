package ir.thepoo7an.north.gl

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Size
import ir.thepoo7an.north.effects.EffectLayer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A rendered photo and its real size (which may be below the capture size, see [PhotoProcessor.limits]). */
class ProcessedPhoto(val bitmap: Bitmap) {
    val width: Int get() = bitmap.width
    val height: Int get() = bitmap.height
}

/**
 * Renders a captured photo through the same film shader as the preview, off screen
 * (EGL pbuffer + framebuffer), so what you see is what you save.
 *
 * All GL work is serialised on one private thread that keeps one long-lived EGL context:
 * creating and tearing an EGL display per render is slow and crashes when two renders
 * (editor preview + export) race each other. Call [process] from [dispatcher].
 */
object PhotoProcessor {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "north-photo-gl").apply { isDaemon = true }
    }

    /** The only thread allowed to touch the shared EGL context. */
    val dispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()

    /**
     * How big a photo this device can process. Four full-size RGBA textures (input, two
     * ping-pong targets, output) plus the readback buffer and the output bitmap are alive at
     * the same time, so the cap is derived from the heap and the GPU's texture limit.
     */
    data class Limits(val maxPixels: Int, val maxSide: Int)

    @Volatile private var cachedLimits: Limits? = null

    // Long-lived EGL state, touched only on the executor thread.
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

    /** Limits for this device. Safe to call from any thread; blocks until the GL probe ran once. */
    fun limits(): Limits = cachedLimits ?: synchronized(this) {
        cachedLimits ?: executor.submit(Callable { limitsOnGlThread() }).get().also { cachedLimits = it }
    }

    /** Scales [width]x[height] down to fit the processing limits, keeping the aspect ratio. */
    fun scaleToFit(width: Int, height: Int): Size {
        if (width <= 0 || height <= 0) return Size(1, 1)
        val l = limits()
        val byPixels = sqrt(l.maxPixels.toDouble() * 0.98 / (width.toDouble() * height))
        val bySide = l.maxSide.toDouble() / max(width, height)
        // Keep the short edge big enough for both LUT and grain passes to be meaningful.
        val byShort = max(MIN_SHORT_EDGE.toDouble(), 1.0) / min(width, height)
        return scaled(width, height, minOf(1.0, byPixels, bySide, byShort))
    }

    /** Scales [width]x[height] down so the long edge is at most [longEdge] (never upscales). */
    fun fitLongEdge(width: Int, height: Int, longEdge: Int): Size {
        if (width <= 0 || height <= 0) return Size(1, 1)
        return scaled(width, height, minOf(1.0, longEdge.toDouble() / max(width, height)))
    }

    private fun scaled(width: Int, height: Int, scale: Double): Size =
        Size(max(1, (width * scale).roundToInt()), max(1, (height * scale).roundToInt()))

    /**
     * Applies [layers] to [src] at [src]'s own size (it must already be inside the limits from
     * [scaleToFit]). [recycleSource] frees [src] as soon as it has been uploaded to the GPU,
     * which matters: a 12 MP bitmap is 48 MB.
     */
    fun process(
        src: Bitmap,
        layers: List<EffectLayer>,
        mirror: Boolean = false,
        recycleSource: Boolean = false,
    ): ProcessedPhoto = try {
        render(src, layers, mirror, recycleSource)
    } finally {
        if (recycleSource && !src.isRecycled) src.recycle()
    }

    private fun render(src: Bitmap, layers: List<EffectLayer>, mirror: Boolean, recycleSource: Boolean): ProcessedPhoto {
        ensureContext()
        val max = IntArray(1); GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, max, 0)
        val input = fit(src, max[0])
        val w = input.width; val h = input.height

        val tex = IntArray(2); GLES30.glGenTextures(2, tex, 0)
        val fbo = IntArray(1); GLES30.glGenFramebuffers(1, fbo, 0)
        val pipeline = FilmPipeline()
        try {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
            params(); GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, input, 0)
            // Free the CPU-side pixels now, not after the readback, to keep the peak down.
            if (recycleSource && !src.isRecycled) src.recycle()
            if (input !== src && !input.isRecycled) input.recycle()

            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[1])
            params(); GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, w, h, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[1], 0)
            val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            check(status == GLES30.GL_FRAMEBUFFER_COMPLETE) { "Framebuffer incomplete: 0x${status.toString(16)}" }

            val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
            pipeline.render(tex[0], false, identity, w, h, layers, target = fbo[0], mirror = mirror)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])

            val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            buf.rewind()
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.copyPixelsFromBuffer(buf)
            return ProcessedPhoto(out)
        } finally {
            pipeline.release()
            GLES30.glDeleteFramebuffers(1, fbo, 0)
            GLES30.glDeleteTextures(2, tex, 0)
        }
    }

    private fun limitsOnGlThread(): Limits {
        ensureContext()
        val maxTex = IntArray(1); GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, maxTex, 0)
        val heapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
        // ~24 bytes per pixel live at once (4 textures + readback + bitmap); spend at most a
        // third of the heap on it, and never more than 12 MP on the GPU pipeline.
        val byHeap = (heapMb.toDouble() * 1024 * 1024 / 24.0).toInt()
        return Limits(
            maxPixels = min(byHeap, MAX_PIPELINE_PIXELS),
            maxSide = max(maxTex[0], 2048),
        )
    }

    private const val MAX_PIPELINE_PIXELS = 12_000_000
    private const val MIN_SHORT_EDGE = 720

    private fun ensureContext() {
        if (context != EGL14.EGL_NO_CONTEXT) {
            EGL14.eglMakeCurrent(display, surface, surface, context)
            return
        }
        val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(d != EGL14.EGL_NO_DISPLAY) { "No EGL display" }
        val ver = IntArray(2)
        check(EGL14.eglInitialize(d, ver, 0, ver, 1)) { "eglInitialize failed" }
        val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        val ok = EGL14.eglChooseConfig(d, intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT */,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE), 0, configs, 0, 1, n, 0)
        check(ok && n[0] > 0) { "No OpenGL ES 3 EGL config" }
        val c = EGL14.eglCreateContext(d, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(c != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
        val s = EGL14.eglCreatePbufferSurface(d, configs[0],
            intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(s != EGL14.EGL_NO_SURFACE) { "eglCreatePbufferSurface failed" }
        check(EGL14.eglMakeCurrent(d, s, s, c)) { "eglMakeCurrent failed" }
        display = d; context = c; surface = s
    }

    private fun fit(b: Bitmap, max: Int): Bitmap {
        val big = max(b.width, b.height)
        if (big <= max) return b
        val s = max.toFloat() / big
        return Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1),
            (b.height * s).toInt().coerceAtLeast(1), true)
    }

    private fun params() {
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
    }
}
