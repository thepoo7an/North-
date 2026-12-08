package ir.thepoo7an.north.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import ir.thepoo7an.north.effects.EffectType
import ir.thepoo7an.north.gl.PhotoProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Capture -> upright bitmap -> film shader at full resolution -> JPEG in Pictures/North with camera EXIF. */
object PhotoCapture {

    private val EXIF_TAGS = listOf(
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
    )

    suspend fun takeAndSave(context: Context, capture: ImageCapture, values: Map<EffectType, Float>): Uri {
        val jpeg = grab(context, capture)
        return withContext(Dispatchers.Default) {
            val srcExif = ExifInterface(ByteArrayInputStream(jpeg))
            val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
            val upright = rotate(decoded, srcExif.rotationDegrees)
            val processed = PhotoProcessor.process(upright, values)
            upright.recycle()
            withContext(Dispatchers.IO) { save(context, processed, srcExif) }.also { processed.recycle() }
        }
    }

    private suspend fun grab(context: Context, capture: ImageCapture): ByteArray =
        suspendCancellableCoroutine { cont ->
            capture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val buf = image.planes[0].buffer
                    val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                    image.close()
                    cont.resume(bytes)
                }
                override fun onError(e: ImageCaptureException) = cont.resumeWithException(e)
            })
        }

    internal fun rotate(b: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return b
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it !== b) b.recycle() }
    }

    internal fun save(context: Context, bmp: Bitmap, srcExif: ExifInterface?): Uri {
        val resolver = context.contentResolver
        val name = "North_${System.currentTimeMillis()}.jpg"
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/North")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
            ?: error("MediaStore insert failed")
        resolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        resolver.openFileDescriptor(uri, "rw")?.use { fd ->
            val out = ExifInterface(fd.fileDescriptor)
            EXIF_TAGS.forEach { tag -> srcExif?.getAttribute(tag)?.let { out.setAttribute(tag, it) } }
            out.setAttribute(ExifInterface.TAG_SOFTWARE, "North")
            out.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            out.saveAttributes()
        }
        if (Build.VERSION.SDK_INT >= 29) {
            cv.clear(); cv.put(MediaStore.Images.Media.IS_PENDING, 0); resolver.update(uri, cv, null, null)
        }
        return uri
    }
}
