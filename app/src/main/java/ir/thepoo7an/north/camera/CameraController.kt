package ir.thepoo7an.north.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.graphics.ImageFormat
import android.util.Size
import android.view.Surface
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import ir.thepoo7an.north.gl.asSurface
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** A photo size the user can pick, bucketed as 12 / 24 / 48 MP (4:3 only). */
data class PhotoSize(val label: String, val size: Size)

/** What the bound camera can do; drives the Pro controls. */
data class CameraCaps(
    val sizes: List<PhotoSize> = emptyList(),
    val sensorRotation: Int = 90,
)

/**
 * Binds CameraX Preview into the GL renderer's SurfaceTexture plus a full-res ImageCapture,
 * and exposes photo size (12/24/48 MP), Natural capture and tap-to-focus.
 */
@SuppressLint("UnsafeOptInUsageError")
@OptIn(ExperimentalCamera2Interop::class)
class CameraController(private val context: Context) {
    var imageCapture: ImageCapture = buildCapture(null, false); private set
    private var camera: Camera? = null
    private var preview: Preview? = null

    fun bind(owner: LifecycleOwner, texture: SurfaceTexture, back: Boolean, photoSize: Size?, natural: Boolean, onCaps: (CameraCaps) -> Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val p = Preview.Builder().build()
            p.setSurfaceProvider(ContextCompat.getMainExecutor(context)) { request ->
                val size = request.resolution
                val surface = texture.asSurface(size.width, size.height)
                request.provideSurface(surface, ContextCompat.getMainExecutor(context)) { surface.release() }
            }
            imageCapture = buildCapture(photoSize, natural)
            val selector = if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
            provider.unbindAll()
            val cam = provider.bindToLifecycle(owner, selector, p, imageCapture)
            camera = cam; preview = p
            onCaps(readCaps(cam))
        }, ContextCompat.getMainExecutor(context))
    }

    /** Tap-to-focus; [x],[y] are 0..1 in the displayed (portrait, upright) preview. */
    fun focus(x: Float, y: Float, sensorRotation: Int) {
        val cam = camera ?: return
        // Undo the display rotation so the point lands in sensor coordinates.
        val (sx, sy) = when (sensorRotation) { 90 -> y to 1f - x; 270 -> 1f - y to x; 180 -> 1f - x to 1f - y; else -> x to y }
        val point = SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(sx, sy)
        cam.cameraControl.startFocusAndMetering(
            FocusMeteringAction.Builder(point).setAutoCancelDuration(4, TimeUnit.SECONDS).build())
    }

    private fun buildCapture(size: Size?, natural: Boolean): ImageCapture {
        val b = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        // Natural capture: minimal processing, keeps the sensor's own grain (no noise reduction / sharpening).
        if (natural) Camera2Interop.Extender(b)
            .setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_OFF)
            .setCaptureRequestOption(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_OFF)
        if (size != null) b.setResolutionSelector(ResolutionSelector.Builder()
            .setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
            .setResolutionStrategy(ResolutionStrategy(size, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
            .build())
        return b.build()
    }

    private fun readCaps(cam: Camera): CameraCaps {
        val info = Camera2CameraInfo.from(cam.cameraInfo)
        val map = info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val all: List<Size> = (map?.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty() +
                map?.getHighResolutionOutputSizes(ImageFormat.JPEG)?.toList().orEmpty())
            .filter { it: Size -> abs(maxOf(it.width, it.height).toFloat() / minOf(it.width, it.height) - 4f / 3f) < 0.02f }
        val sizes = listOf(12, 24, 48).mapNotNull { mp ->
            all.filter { abs(it.width.toLong() * it.height / 1e6f - mp) <= mp * 0.2f }
                .maxByOrNull { it.width.toLong() * it.height }?.let { PhotoSize("${mp}MP", it) }
        }
        return CameraCaps(
            sizes = sizes,
            sensorRotation = cam.cameraInfo.getSensorRotationDegrees(Surface.ROTATION_0),
        )
    }
}
