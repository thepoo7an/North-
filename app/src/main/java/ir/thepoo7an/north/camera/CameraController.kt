package ir.thepoo7an.north.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.graphics.ImageFormat
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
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
    val evRange: IntRange = 0..0,
    val evStep: Float = 0f,
    val iso: Range<Int>? = null,          // null = no manual sensor control
    val exposureNs: Range<Long>? = null,
    val sensorRotation: Int = 90,
)

/**
 * Binds CameraX Preview into the GL renderer's SurfaceTexture plus a full-res ImageCapture,
 * and exposes resolution choice, EV, tap-to-focus and manual ISO / shutter (Camera2 interop).
 */
@SuppressLint("UnsafeOptInUsageError")
@OptIn(ExperimentalCamera2Interop::class)
class CameraController(private val context: Context) {
    var imageCapture: ImageCapture = buildCapture(null); private set
    private var camera: Camera? = null
    private var preview: Preview? = null

    fun bind(owner: LifecycleOwner, texture: SurfaceTexture, back: Boolean, photoSize: Size?, onCaps: (CameraCaps) -> Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val p = Preview.Builder().build()
            p.setSurfaceProvider(ContextCompat.getMainExecutor(context)) { request ->
                val size = request.resolution
                val surface = texture.asSurface(size.width, size.height)
                request.provideSurface(surface, ContextCompat.getMainExecutor(context)) { surface.release() }
            }
            imageCapture = buildCapture(photoSize)
            val selector = if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
            provider.unbindAll()
            val cam = provider.bindToLifecycle(owner, selector, p, imageCapture)
            camera = cam; preview = p
            onCaps(readCaps(cam))
        }, ContextCompat.getMainExecutor(context))
    }

    fun setExposureIndex(i: Int) { camera?.cameraControl?.setExposureCompensationIndex(i) }

    /** Tap-to-focus; [x],[y] are 0..1 in the displayed (portrait, upright) preview. */
    fun focus(x: Float, y: Float, sensorRotation: Int) {
        val cam = camera ?: return
        // Undo the display rotation so the point lands in sensor coordinates.
        val (sx, sy) = when (sensorRotation) { 90 -> y to 1f - x; 270 -> 1f - y to x; 180 -> 1f - x to 1f - y; else -> x to y }
        val point = SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(sx, sy)
        cam.cameraControl.startFocusAndMetering(
            FocusMeteringAction.Builder(point).setAutoCancelDuration(4, TimeUnit.SECONDS).build())
    }

    /** Manual ISO and shutter; pass nulls to return to auto exposure. */
    fun setManual(iso: Int?, exposureNs: Long?) {
        val cam = camera ?: return
        val opts = CaptureRequestOptions.Builder()
        if (iso != null && exposureNs != null) {
            opts.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            opts.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            opts.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposureNs)
        } else {
            opts.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
        }
        Camera2CameraControl.from(cam.cameraControl).captureRequestOptions = opts.build()
    }

    private fun buildCapture(size: Size?): ImageCapture {
        val b = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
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
        val caps = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val manual = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in caps
        val ev = cam.cameraInfo.exposureState
        return CameraCaps(
            sizes = sizes,
            evRange = ev.exposureCompensationRange.lower..ev.exposureCompensationRange.upper,
            evStep = ev.exposureCompensationStep.toFloat(),
            iso = if (manual) info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE) else null,
            exposureNs = if (manual) info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE) else null,
            sensorRotation = cam.cameraInfo.getSensorRotationDegrees(Surface.ROTATION_0),
        )
    }
}
