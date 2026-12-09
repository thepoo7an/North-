package ir.thepoo7an.north.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import ir.thepoo7an.north.effects.EffectLayer
import ir.thepoo7an.north.gl.PhotoProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** What a capture produced: the file, the size actually saved and the size the sensor gave. */
data class SavedPhoto(
    val uri: Uri,
    val width: Int,
    val height: Int,
    val sourceWidth: Int,
    val sourceHeight: Int,
) {
    /** True when the pipeline had to shrink the sensor output (see [PhotoProcessor.limits]). */
    val downscaled: Boolean get() = width.toLong() * height < sourceWidth.toLong() * sourceHeight
}

/** Capture -> upright bitmap -> film shader at full resolution -> JPEG in Pictures/North with camera EXIF. */
object PhotoCapture {

    private val EXIF_TAGS = listOf(
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
    )

    /**
     * Grabs a JPEG from [capture], renders it through the film pipeline and saves it.
     *
     * [front] is the lens, not a preference: selfies are mirrored to match the preview, except
     * on the OEMs that already bake the mirror into the file's EXIF orientation (we then must
     * not mirror a second time). The decode is capped by [PhotoProcessor.scaleToFit], so a
     * 48 MP sensor capture never allocates a 192 MB bitmap.
     */
    suspend fun takeAndSave(
        context: Context,
        capture: ImageCapture,
        layers: List<EffectLayer>,
        front: Boolean = false,
    ): SavedPhoto {
        val jpeg = grab(context, capture)
        val srcExif = ExifInterface(ByteArrayInputStream(jpeg))
        val source = bounds(jpeg)
        val target = PhotoProcessor.scaleToFit(source.width, source.height)
        // Some front cameras write the selfie's flip into EXIF instead of the pixels. Bake the
        // rotation and that flip into the bitmap, then mirror only if the preview was mirrored
        // but the file was not, so the saved photo ends up with exactly one flip.
        val flippedInFile = isFlipped(srcExif)
        val mirror = if (front) !flippedInFile else flippedInFile

        val processed = withContext(PhotoProcessor.dispatcher) {
            val decoded = decode(jpeg, target)
            val upright = orient(decoded, srcExif.rotationDegrees, flippedInFile)
            PhotoProcessor.process(upright, layers, mirror = mirror, recycleSource = true)
        }
        val uri = try {
            withContext(Dispatchers.IO) { save(context, processed.bitmap, srcExif) }
        } finally {
            processed.bitmap.recycle()
        }
        return SavedPhoto(uri, processed.width, processed.height, source.width, source.height)
    }

    private fun bounds(jpeg: ByteArray): Size {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o)
        check(o.outWidth > 0 && o.outHeight > 0) { "Can't read capture size" }
        return Size(o.outWidth, o.outHeight)
    }

    /** Decodes [jpeg] as close to [target] as possible, so the peak allocation stays near the cap. */
    private fun decode(jpeg: ByteArray, target: Size): Bitmap {
        val b = bounds(jpeg)
        var sample = 1
        while (b.width / (sample * 2) >= target.width && b.height / (sample * 2) >= target.height) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size,
            BitmapFactory.Options().apply { inSampleSize = sample }) ?: error("Can't decode the capture")
        if (decoded.width == target.width && decoded.height == target.height) return decoded
        val scaled = Bitmap.createScaledBitmap(decoded, target.width, target.height, true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private suspend fun grab(context: Context, capture: ImageCapture): ByteArray =
        suspendCancellableCoroutine { cont ->
            capture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bytes = try {
                        val buf = image.planes[0].buffer
                        ByteArray(buf.remaining()).also { buf.get(it) }
                    } finally {
                        image.close()
                    }
                    cont.resume(bytes)
                }
                override fun onError(e: ImageCaptureException) = cont.resumeWithException(e)
            })
        }

    /**
     * True when the file's orientation already encodes a horizontal/vertical flip. Some
     * front cameras write a mirrored capture this way instead of unmirrored pixels.
     */
    private fun isFlipped(exif: ExifInterface): Boolean = when (
        exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL, ExifInterface.ORIENTATION_FLIP_VERTICAL,
        ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE -> true
        else -> false
    }

    /** Decodes [uri] upright, downsampled so the long edge is about [maxLongEdge]. For previews. */
    suspend fun loadUpright(context: Context, uri: Uri, maxLongEdge: Int): Bitmap = withContext(Dispatchers.IO) {
        val source = boundsOf(context, uri)
        val target = PhotoProcessor.fitLongEdge(source.width, source.height, maxLongEdge)
        val decoded = decodeSampled(target) { context.contentResolver.openInputStream(uri) }
        val exif = readExif(context, uri)
        orient(decoded, exif?.rotationDegrees ?: 0, exif?.let(::isFlipped) == true)
    }

    /**
     * Renders a photo from the gallery through the pipeline and saves it next to North's own
     * captures. Same memory cap as [takeAndSave]; the source keeps its own EXIF.
     */
    suspend fun exportEdited(context: Context, uri: Uri, layers: List<EffectLayer>): SavedPhoto {
        val source = boundsOf(context, uri)
        val target = PhotoProcessor.scaleToFit(source.width, source.height)
        val exif = readExif(context, uri)
        val processed = withContext(PhotoProcessor.dispatcher) {
            val decoded = decodeSampled(target) { context.contentResolver.openInputStream(uri) }
            val upright = orient(decoded, exif?.rotationDegrees ?: 0, exif?.let(::isFlipped) == true)
            PhotoProcessor.process(upright, layers, recycleSource = true)
        }
        val saved = try {
            withContext(Dispatchers.IO) { save(context, processed.bitmap, exif) }
        } finally {
            processed.bitmap.recycle()
        }
        return SavedPhoto(saved, processed.width, processed.height, source.width, source.height)
    }

    private fun boundsOf(context: Context, uri: Uri): Size {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        check(o.outWidth > 0 && o.outHeight > 0) { "Can't decode image" }
        return Size(o.outWidth, o.outHeight)
    }

    private fun readExif(context: Context, uri: Uri): ExifInterface? =
        runCatching { context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) } }.getOrNull()

    private inline fun decodeSampled(target: Size, open: () -> InputStream?): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, o) }
        check(o.outWidth > 0 && o.outHeight > 0) { "Can't decode image" }
        var sample = 1
        while (o.outWidth / (sample * 2) >= target.width && o.outHeight / (sample * 2) >= target.height) sample *= 2
        val decoded = open()?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Can't decode image")
        if (decoded.width == target.width && decoded.height == target.height) return decoded
        val scaled = Bitmap.createScaledBitmap(decoded, target.width, target.height, true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    /** Bakes EXIF rotation and an EXIF-encoded flip into the pixels; recycles the input. */
    internal fun orient(b: Bitmap, degrees: Int, flip: Boolean): Bitmap {
        if (degrees == 0 && !flip) return b
        val m = Matrix().apply {
            if (flip) postScale(-1f, 1f)
            if (degrees != 0) postRotate(degrees.toFloat())
        }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it !== b) b.recycle() }
    }

    internal fun save(context: Context, bmp: Bitmap, srcExif: ExifInterface?): Uri {
        val resolver = context.contentResolver
        val name = "North_${System.currentTimeMillis()}.jpg"
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/North")
            put(MediaStore.Images.Media.IS_PENDING, 1)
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
        publish(resolver, uri)
        return uri
    }

    /**
     * Clears IS_PENDING so the item becomes visible to the gallery.
     *
     * From Android 16 (API 36) MediaStore rejects updates that carry RELATIVE_PATH for an
     * existing item, so only the pending flag is sent there; older releases accept both and
     * keeping the path avoids a rare re-encoding path on some OEMs.
     */
    internal fun publish(resolver: android.content.ContentResolver, uri: Uri) {
        val cv = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        if (Build.VERSION.SDK_INT < 36) {
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, "")
        }
        runCatching { resolver.update(uri, cv, null, null) }
    }
}
