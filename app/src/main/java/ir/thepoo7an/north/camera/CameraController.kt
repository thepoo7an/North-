package ir.thepoo7an.north.camera

import android.content.Context
import android.graphics.SurfaceTexture
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import ir.thepoo7an.north.gl.asSurface

/** Binds CameraX Preview into the GL renderer's SurfaceTexture, plus a full-res ImageCapture. */
class CameraController(private val context: Context) {
    val imageCapture: ImageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .build()

    fun bind(owner: LifecycleOwner, texture: SurfaceTexture, back: Boolean = true) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(ContextCompat.getMainExecutor(context)) { request ->
                val size = request.resolution
                val surface = texture.asSurface(size.width, size.height)
                request.provideSurface(surface, ContextCompat.getMainExecutor(context)) { surface.release() }
            }
            val selector = if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
            provider.unbindAll()
            provider.bindToLifecycle(owner, selector, preview, imageCapture)
        }, ContextCompat.getMainExecutor(context))
    }
}
