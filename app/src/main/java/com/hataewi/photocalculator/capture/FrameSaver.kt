package com.hataewi.photocalculator.capture

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.location.Location
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.hataewi.photocalculator.camera.CapturedFrame
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** EXIF payload written next to the pixels. */
class ExifData(
    val aperture: Float?,
    val shutterSeconds: Double?,
    val iso: Int?,
    val ev100: Double?,
    val location: Location?,
)

/**
 * Writes a captured frame into `Pictures/PhotoCalculator` with the exposure
 * parameters and, when available, the GPS position in EXIF.
 */
object FrameSaver {

    private const val ALBUM = "PhotoCalculator"
    private const val JPEG_QUALITY = 95

    fun save(
        context: Context,
        frame: CapturedFrame,
        exif: ExifData,
        stampLines: List<String>?,
    ): Uri? {
        return runCatching {
            val bytes = if (stampLines.isNullOrEmpty()) {
                frame.jpeg
            } else {
                val stamped = drawStamp(frame.bitmap, stampLines)
                ByteArrayOutputStream().use { out ->
                    stamped.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    out.toByteArray()
                }
            }
            val withExif = writeExif(context, bytes, exif)
            insertIntoGallery(context, withExif, fileName())
        }.getOrNull()
    }

    private fun fileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "PhotoCalculator_$stamp.jpg"
    }

    /** EXIF is written to a cache copy because MediaStore owns the final file. */
    private fun writeExif(context: Context, jpeg: ByteArray, data: ExifData): ByteArray {
        val temp = File(context.cacheDir, "exif_${System.nanoTime()}.jpg")
        return try {
            temp.writeBytes(jpeg)
            val exif = ExifInterface(temp.absolutePath)
            data.aperture?.let { exif.setAttribute(ExifInterface.TAG_F_NUMBER, it.toString()) }
            data.shutterSeconds?.let { exif.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, it.toString()) }
            data.iso?.let {
                // EXIF 2.3 renamed ISOSpeedRatings to PhotographicSensitivity; it is the
                // same tag id, so writing the modern name stays readable everywhere.
                exif.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, it.toString())
            }
            data.ev100?.let {
                exif.setAttribute(
                    ExifInterface.TAG_USER_COMMENT,
                    "EV100=" + String.format(Locale.US, "%.1f", it),
                )
            }
            exif.setAttribute(ExifInterface.TAG_SOFTWARE, "PhotoCalculator")
            // ExifInterface leaves the pixel dimensions at 0 unless told otherwise.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                exif.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, bounds.outWidth.toString())
                exif.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, bounds.outHeight.toString())
            }
            data.location?.let { exif.setLatLong(it.latitude, it.longitude) }
            exif.saveAttributes()
            temp.readBytes()
        } finally {
            temp.delete()
        }
    }

    private fun insertIntoGallery(context: Context, jpeg: ByteArray, name: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + File.separator + ALBUM,
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return null
        val written = resolver.openOutputStream(uri)?.use { it.write(jpeg) }
        if (written == null) {
            resolver.delete(uri, null, null)
            return null
        }
        val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        resolver.update(uri, published, null, null)
        return uri
    }

    /** Burns the exposure parameters into the bottom of the frame. */
    fun drawStamp(bitmap: Bitmap, lines: List<String>): Bitmap {
        val mutable = bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return bitmap
        val canvas = Canvas(mutable)
        val width = mutable.width.toFloat()
        val height = mutable.height.toFloat()
        val padding = width * 0.018f
        val textSize = (width * 0.028f).coerceAtLeast(18f)
        val lineHeight = textSize * 1.4f
        val blockHeight = lineHeight * lines.size + padding * 1.5f

        val background = Paint().apply { color = Color.argb(150, 0, 0, 0) }
        canvas.drawRect(0f, height - blockHeight, width, height, background)

        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            typeface = Typeface.MONOSPACE
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
        }
        lines.forEachIndexed { index, line ->
            val baseline = height - blockHeight + padding + lineHeight * (index + 0.8f)
            canvas.drawText(line, padding, baseline, text)
        }
        return mutable
    }
}
