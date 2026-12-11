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
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import android.util.Range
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
    val hasFlash: Boolean = false,
    /** Zoom range, starting at 1x. [maxZoom] is 1 on lenses without optical/digital zoom. */
    val maxZoom: Float = 1f,
    val evRange: ClosedFloatingPointRange<Float> = -2f..2f,
)

/** Flash mode for the *still* capture; the torch is a separate, independent light. */
enum class FlashMode { Auto, On, Off }

/**
 * Binds CameraX Preview into the GL renderer's SurfaceTexture plus a full-res ImageCapture,
 * and exposes photo size (12/24/48 MP), Natural capture and tap-to-focus.
 */
@SuppressLint("UnsafeOptInUsageError")
@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
class CameraController(private val context: Context) {
    var imageCapture: ImageCapture = buildCapture(null, false); private set
    private var camera: Camera? = null
    var videoCapture: VideoCapture<Recorder>? = null; private set
    private var recording: Recording? = null
    val isRecording get() = recording != null

    /** Records to a temp file; [onDone] gets the file once finalized (null on error). */
    @SuppressLint("MissingPermission")
    fun startRecording(withAudio: Boolean, onDone: (java.io.File?) -> Unit) {
        val vc = videoCapture ?: return
        val file = java.io.File(context.cacheDir, "north_rec_${System.currentTimeMillis()}.mp4")
        recording = vc.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
            .apply { if (withAudio) withAudioEnabled() }
            .start(ContextCompat.getMainExecutor(context)) { e ->
                if (e is VideoRecordEvent.Finalize) {
                    recording = null
                    onDone(if (e.hasError() && e.error != VideoRecordEvent.Finalize.ERROR_NONE && !file.exists()) null else file)
                }
            }
    }
    fun stopRecording() { recording?.stop() }
    private var preview: Preview? = null

    fun setFlash(mode: FlashMode) {
        imageCapture.flashMode = when (mode) {
            FlashMode.Auto -> ImageCapture.FLASH_MODE_AUTO
            FlashMode.On -> ImageCapture.FLASH_MODE_ON
            FlashMode.Off -> ImageCapture.FLASH_MODE_OFF
        }
    }

    /** Torch is a preview-camera property, so it has to be re-applied after every rebind. */
    fun setTorch(on: Boolean) {
        camera?.cameraControl?.enableTorch(on)
    }

    /** Exposure compensation in EV, clamped to the device's own range by CameraX. */
    fun setExposure(index: Int) {
        camera?.cameraControl?.setExposureCompensationIndex(index)
    }

    /** Linear zoom, 1x .. [CameraCaps.maxZoom]. */
    fun setZoom(ratio: Float) {
        camera?.cameraControl?.setZoomRatio(ratio.coerceAtLeast(1f))
    }

    /**
     * [onTransform] reports how the sensor buffer must be turned and mirrored to reach the
     * screen. CameraX documents this on the SurfaceRequest itself (rotationDegrees is a
     * clockwise turn, then isMirroring), and it changes with the lens, the display rotation
     * and the device — so it is read per bind instead of being hard-coded.
     */
    fun bind(
        owner: LifecycleOwner, texture: SurfaceTexture, back: Boolean, photoSize: Size?,
        natural: Boolean, video: Boolean,
        onCaps: (CameraCaps) -> Unit,
        onTransform: (degrees: Int, mirror: Boolean, bufferAspect: Float) -> Unit,
    ) {
        // Rebinding replaces the camera object, so the torch state and zoom are re-applied by
        // the caller after onCaps fires (see CameraScreen).
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            // CameraX derives the turn from the *target* rotation of the use case, not from the
            // display. A use case built without one defaults to Surface.ROTATION_0, which on a
            // portrait phone is still landscape: the preview is never turned, which is exactly
            // the sideways/90-degree image this app kept showing. Bind it to the display.
            val target = targetRotation()
            val p = Preview.Builder().setTargetRotation(target).build()
            p.setSurfaceProvider(ContextCompat.getMainExecutor(context)) { request ->
                val size = request.resolution
                // The buffer is landscape (w x h); the display turn comes from CameraX, which
                // reports it through the public listener (the getter itself is @RestrictTo).
                val aspect = size.width.toFloat() / size.height.toFloat()
                onTransform(0, false, aspect)
                request.setTransformationInfoListener(ContextCompat.getMainExecutor(context)) { info ->
                    onTransform(info.rotationDegrees, info.isMirroring, aspect)
                }
                val surface = texture.asSurface(size.width, size.height)
                request.provideSurface(surface, ContextCompat.getMainExecutor(context)) { surface.release() }
            }
            imageCapture = buildCapture(photoSize, natural).also { it.targetRotation = target }
            val selector = if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
            provider.unbindAll()
            // Video mode binds 4:3, 24 fps recording instead of the still capture (like West).
            val cam = if (video) {
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.fromOrderedList(listOf(Quality.FHD, Quality.HD),
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
                    .setAspectRatio(AspectRatio.RATIO_4_3)
                    .build()
                videoCapture = VideoCapture.Builder(recorder)
                    .setTargetFrameRate(Range(24, 24))
                    .setTargetRotation(target)
                    .build()
                provider.bindToLifecycle(owner, selector, p, videoCapture)
            } else provider.bindToLifecycle(owner, selector, p, imageCapture)
            camera = cam; preview = p
            onCaps(readCaps(cam))
        }, ContextCompat.getMainExecutor(context))
    }

    /**
     * The display's current rotation. Read fresh on every bind so a rebind after an activity
     * recreate picks up the new orientation instead of keeping the stale value.
     */
    private fun targetRotation(): Int {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager
            ?: return Surface.ROTATION_0
        // getDefaultDisplay() is deprecated from API 30; DisplayManager is the replacement but
        // is itself API 30+, so the old path stays as the fallback for Android 10/11.
        return if (android.os.Build.VERSION.SDK_INT >= 30) {
            (context.getSystemService(android.hardware.display.DisplayManager::class.java))
                ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation ?: wm.defaultDisplay.rotation
        } else {
            @Suppress("DEPRECATION")
            wm.defaultDisplay.rotation
        }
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
        val zoomState = cam.cameraInfo.zoomState.value
        return CameraCaps(
            sizes = sizes,
            sensorRotation = cam.cameraInfo.getSensorRotationDegrees(Surface.ROTATION_0),
            hasFlash = cam.cameraInfo.hasFlashUnit(),
            maxZoom = zoomState?.maxZoomRatio ?: 1f,
            evRange = cam.cameraInfo.exposureState.exposureCompensationRange
                .let { it.lower.toFloat()..it.upper.toFloat() },
        )
    }
}
