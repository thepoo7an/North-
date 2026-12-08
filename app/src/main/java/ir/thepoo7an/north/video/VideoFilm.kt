@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package ir.thepoo7an.north.video

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.GLES30
import android.opengl.Matrix
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Size
import androidx.media3.common.GlObjectsProvider
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.DefaultGlObjectsProvider
import androidx.media3.effect.DefaultVideoFrameProcessor
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import ir.thepoo7an.north.effects.EffectLayer
import ir.thepoo7an.north.gl.FilmPipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Runs the same multi-pass film pipeline on every video frame inside Media3's GL chain. */
class FilmGlEffect(private val layers: List<EffectLayer>) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(layers)

    private class Program(private val layers: List<EffectLayer>) : BaseGlShaderProgram(false, 1) {
        private var pipeline: FilmPipeline? = null
        private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        private var w = 0; private var h = 0

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            w = inputWidth; h = inputHeight
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            val p = pipeline ?: FilmPipeline().also { pipeline = it }
            val fb = IntArray(1)
            GLES30.glGetIntegerv(GLES30.GL_FRAMEBUFFER_BINDING, fb, 0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            p.render(inputTexId, false, identity, w, h, layers, fb[0])
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fb[0])
        }

        override fun release() {
            super.release()
            pipeline?.release(); pipeline = null
        }
    }
}

/** Our shaders need OpenGL ES 3 (3D LUT textures), so ask Media3 for an ES 3 context. */
private class Es3GlObjects(private val d: GlObjectsProvider = DefaultGlObjectsProvider()) : GlObjectsProvider by d {
    override fun createEglContext(eglDisplay: EGLDisplay, openGlVersion: Int, configAttributes: IntArray): EGLContext =
        d.createEglContext(eglDisplay, 3, configAttributes)
}

object VideoFilm {
    /** Applies [layers] to [input] and saves the result to Movies/North. Returns the new item. */
    suspend fun exportToGallery(context: Context, input: Uri, layers: List<EffectLayer>): Uri {
        val out = File(context.cacheDir, "north_export_${System.currentTimeMillis()}.mp4")
        try {
            // A video export takes seconds; if it dies with the caller's scope (a back press
            // or a trip to the gallery) the recording is lost, so it finishes on its own.
            return withContext(NonCancellable) {
                transform(context, input, layers, out)
                withContext(Dispatchers.IO) { save(context, out) }
            }
        } finally { out.delete() }
    }

    private suspend fun transform(context: Context, input: Uri, layers: List<EffectLayer>, out: File) =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Unit> { cont ->
                val item = EditedMediaItem.Builder(MediaItem.fromUri(input))
                    .setEffects(Effects(emptyList(), if (layers.any { it.enabled }) listOf(FilmGlEffect(layers)) else emptyList()))
                    .build()
                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setVideoFrameProcessorFactory(
                        DefaultVideoFrameProcessor.Factory.Builder().setGlObjectsProvider(Es3GlObjects()).build())
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) { cont.resume(Unit) }
                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            cont.resumeWithException(exportException)
                        }
                    })
                    .build()
                transformer.start(item, out.path)
                cont.invokeOnCancellation { transformer.cancel() }
            }
        }

    private fun save(context: Context, file: File): Uri {
        val resolver = context.contentResolver
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name.replace("north_export", "North"))
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/North")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)!!
        resolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
        cv.clear(); cv.put(MediaStore.Video.Media.IS_PENDING, 0); resolver.update(uri, cv, null, null)
        return uri
    }
}
