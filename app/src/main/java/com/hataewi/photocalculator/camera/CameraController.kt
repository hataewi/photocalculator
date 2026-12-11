package com.hataewi.photocalculator.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.LifecycleOwner
import com.hataewi.photocalculator.meter.ExposureMath
import com.hataewi.photocalculator.meter.FrameStats
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors

/** One shot: original JPEG bytes for saving plus a decoded bitmap for the simulator. */
class CapturedFrame(val jpeg: ByteArray, val bitmap: Bitmap)

/** Everything a single measurement pass produced. */
class CameraReading(
    val ev100: Double? = null,
    val iso: Int? = null,
    val shutterSec: Double? = null,
    val meanY: Double? = null,
    val meanU: Double? = null,
    val meanV: Double? = null,
    val histogram: IntArray? = null,
    val fromAe: Boolean = false,
)

/**
 * CameraX pipeline that behaves like an exposure meter.
 *
 * - [CaptureResult] through Camera2Interop gives the real AE exposure time and
 *   ISO, which is the most accurate EV source an Android phone can offer.
 * - [ImageAnalysis] gives the luma histogram and the mean colour, which double
 *   as the fallback meter and as the histogram/colour-temperature source.
 *
 * Camera2Interop is still marked experimental by CameraX, hence the opt-in.
 */
@OptIn(ExperimentalCamera2Interop::class)
class CameraController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val previewView: PreviewView,
) {

    var onReading: ((CameraReading) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onDeviceAperture: ((Float) -> Unit)? = null
    var onLensChanged: ((Boolean) -> Unit)? = null

    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val captureExecutor = Executors.newSingleThreadExecutor()
    private val lock = Any()

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
    private var started = false
    private var useFrontLens = false

    private var aeEv: Double? = null
    private var aeIso: Int? = null
    private var aeShutter: Double? = null
    private var lastStats: FrameStats? = null
    private var lastEmit = 0L
    private var lastAnalysis = 0L

    fun start() {
        if (started) return
        started = true
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (!started) return@addListener
            runCatching { future.get() }
                .onSuccess { provider -> runCatching { bind(provider) }.onFailure { report(it) } }
                .onFailure { report(it) }
        }, ContextCompat.getMainExecutor(context))
    }

    fun stop() {
        started = false
        runCatching { cameraProvider?.unbindAll() }
        cameraProvider = null
        imageCapture = null
        analysisExecutor.shutdown()
        captureExecutor.shutdown()
    }

    /** Captures a still frame; the callback runs on a background thread. */
    fun capture(onResult: (CapturedFrame?) -> Unit) {
        val capture = imageCapture
        if (capture == null) {
            onResult(null)
            return
        }
        capture.takePicture(
            captureExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        val bitmap = if (image.format == ImageFormat.JPEG) decodeJpeg(bytes) else null
                        if (bitmap != null) onResult(CapturedFrame(bytes, bitmap)) else onResult(null)
                    } catch (t: Throwable) {
                        report(t)
                        onResult(null)
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    report(exception)
                    onResult(null)
                }
            },
        )
    }

    /** Flips between the back and the front camera. */
    fun switchLens() {
        val provider = cameraProvider ?: return
        val target = !useFrontLens
        useFrontLens = target
        val result = runCatching { bind(provider) }
        if (result.isFailure) {
            // A device without a usable selfie camera falls back to the main one.
            useFrontLens = !target
            runCatching { bind(provider) }
            report(result.exceptionOrNull() ?: IllegalStateException("camera switch failed"))
        }
        onLensChanged?.invoke(useFrontLens)
    }

    private fun bind(provider: ProcessCameraProvider) {
        cameraProvider = provider
        runCatching { provider.unbindAll() }
        // A rebind (lens switch) must not mix the previous camera's readings in.
        synchronized(lock) {
            aeEv = null
            aeIso = null
            aeShutter = null
            lastStats = null
        }
        val selector = if (useFrontLens) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        val captureCallback = object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                session: CameraCaptureSession,
                request: CaptureRequest,
                result: TotalCaptureResult,
            ) {
                val exposureNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
                val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
                val aperture = result.get(CaptureResult.LENS_APERTURE)
                if (exposureNs != null && iso != null && aperture != null && exposureNs > 0 && iso > 0) {
                    val seconds = exposureNs / 1_000_000_000.0
                    synchronized(lock) {
                        aeIso = iso
                        aeShutter = seconds
                        aeEv = ExposureMath.ev100(aperture.toDouble(), seconds, iso)
                    }
                    emit()
                }
            }
        }

        val previewBuilder = Preview.Builder()
        Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(captureCallback)
        val preview = previewBuilder.build().apply {
            setSurfaceProvider(previewView.surfaceProvider)
        }

        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        analysis.setAnalyzer(analysisExecutor) { proxy ->
            val now = System.currentTimeMillis()
            if (now - lastAnalysis < ANALYSIS_INTERVAL_MS) {
                proxy.close()
                return@setAnalyzer
            }
            lastAnalysis = now
            try {
                val y = proxy.planes[0]
                val u = proxy.planes[1]
                val v = proxy.planes[2]
                val stats = FrameStats.fromYuv420(
                    width = proxy.width,
                    height = proxy.height,
                    y = y.buffer,
                    yRowStride = y.rowStride,
                    yPixelStride = y.pixelStride,
                    u = u.buffer,
                    uRowStride = u.rowStride,
                    uPixelStride = u.pixelStride,
                    v = v.buffer,
                    vRowStride = v.rowStride,
                    vPixelStride = v.pixelStride,
                )
                synchronized(lock) { lastStats = stats }
                emit()
            } catch (t: Throwable) {
                Log.w(TAG, "frame analysis failed", t)
            } finally {
                proxy.close()
            }
        }

        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
        imageCapture = capture

        val camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis, capture)
        Camera2CameraInfo.from(camera.cameraInfo)
            .getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
            ?.firstOrNull()
            ?.let { onDeviceAperture?.invoke(it) }
    }

    /**
     * Publishes the latest reading. The AE values are refreshed on every frame, but
     * the UI is fed at most [MIN_EMIT_INTERVAL_MS] apart so a 30 fps stream does not
     * turn into a 30 Hz recomposition storm.
     */
    private fun emit() {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            if (now - lastEmit < MIN_EMIT_INTERVAL_MS) return
            lastEmit = now
        }
        val reading: CameraReading
        synchronized(lock) {
            val stats = lastStats
            val lumaEv = stats?.takeIf { it.meanY > 1.0 }?.let { ExposureMath.luminanceToEv(it.meanY) }
            reading = CameraReading(
                ev100 = aeEv ?: lumaEv,
                iso = aeIso,
                shutterSec = aeShutter,
                meanY = stats?.meanY,
                meanU = stats?.meanU,
                meanV = stats?.meanV,
                histogram = stats?.histogram,
                fromAe = aeEv != null,
            )
        }
        onReading?.invoke(reading)
    }

    private fun decodeJpeg(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / (sample * 2) >= 1200) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        return applyExifRotation(decoded, bytes)
    }

    /** ImageCapture writes landscape pixels plus an EXIF rotation; make them upright. */
    private fun applyExifRotation(bitmap: Bitmap, jpeg: ByteArray): Bitmap {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(jpeg)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun report(t: Throwable) {
        Log.e(TAG, "camera failure", t)
        onError?.invoke(t.message ?: t.javaClass.simpleName)
    }

    private companion object {
        const val TAG = "CameraController"

        /** Upper bound for UI updates: about twelve per second is plenty for a meter. */
        const val MIN_EMIT_INTERVAL_MS = 80L

        /** The histogram and the colour temperature do not need every frame. */
        const val ANALYSIS_INTERVAL_MS = 100L
    }
}
