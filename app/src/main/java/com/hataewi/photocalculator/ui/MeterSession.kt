package com.hataewi.photocalculator.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.hataewi.photocalculator.R
import com.hataewi.photocalculator.camera.CameraController
import com.hataewi.photocalculator.camera.CameraReading
import com.hataewi.photocalculator.camera.CapturedFrame
import com.hataewi.photocalculator.camera.SensorMeter
import com.hataewi.photocalculator.capture.ExifData
import com.hataewi.photocalculator.capture.FrameSaver
import com.hataewi.photocalculator.meter.ColorTemp
import com.hataewi.photocalculator.meter.ExposureMath
import com.hataewi.photocalculator.meter.ExposureRules
import com.hataewi.photocalculator.meter.ExposureState
import com.hataewi.photocalculator.meter.MeterMode
import com.hataewi.photocalculator.meter.Param
import com.hataewi.photocalculator.settings.AppPrefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Owns everything that survives recomposition: the camera pipeline, the light
 * sensor, the current exposure state and the frozen frame.
 */
class MeterSession(
    private val context: Context,
    private val prefs: AppPrefs,
) {

    var exposure by mutableStateOf(ExposureState(baseIso = prefs.baseIso))
        private set

    var reading by mutableStateOf<CameraReading?>(null)
        private set

    var cct by mutableStateOf<Int?>(null)
        private set

    var histogram by mutableStateOf(IntArray(0))
        private set

    var lux by mutableStateOf<Float?>(null)
        private set

    var cameraError by mutableStateOf<String?>(null)

    var frozen by mutableStateOf<CapturedFrame?>(null)
        private set

    var message by mutableStateOf<String?>(null)

    var lastSavedUri by mutableStateOf<Uri?>(null)

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private var camera: CameraController? = null
    private var sensor: SensorMeter? = null
    private var apertureApplied = false
    private var lastPreview: PreviewView? = null
    private var lastOwner: LifecycleOwner? = null

    val sensorAvailable: Boolean get() = sensor?.available == true

    fun attach(previewView: PreviewView, lifecycleOwner: LifecycleOwner) {
        if (camera != null) return
        lastPreview = previewView
        lastOwner = lifecycleOwner

        val controller = CameraController(context, lifecycleOwner, previewView)
        controller.onReading = { value -> main.post { onReading(value) } }
        controller.onError = { error -> main.post { cameraError = error } }
        controller.onDeviceAperture = { aperture ->
            main.post {
                if (!apertureApplied && Param.APERTURE !in exposure.locked) {
                    apertureApplied = true
                    exposure = ExposureRules.applyMeasurement(
                        exposure.copy(aperture = com.hataewi.photocalculator.meter.Stops.closestAperture(aperture.toDouble())),
                        exposure.effectiveEv100,
                    )
                }
            }
        }
        controller.start()
        camera = controller

        val meter = SensorMeter(context)
        meter.onLux = { value -> main.post { onLux(value) } }
        if (meter.available) meter.start()
        sensor = meter
    }

    fun detach() {
        camera?.stop()
        camera = null
        sensor?.stop()
        sensor = null
    }

    /** Restarts the pipeline after a camera error. */
    fun retryCamera() {
        val preview = lastPreview ?: return
        val owner = lastOwner ?: return
        cameraError = null
        detach()
        attach(preview, owner)
    }

    fun dismissMessage() {
        message = null
    }

    fun setMode(mode: MeterMode) {
        if (exposure.mode == mode) return
        cameraError = null
        exposure = exposure.withMode(mode)
        recompute()
    }

    fun toggleLock(param: Param) {
        exposure = ExposureRules.toggleLock(exposure, param)
    }

    fun step(param: Param, up: Boolean) {
        exposure = ExposureRules.step(exposure, param, up)
    }

    fun setManualEv(value: Double) {
        exposure = exposure.copy(manualEv100 = value, mode = MeterMode.MANUAL)
        recompute()
    }

    fun refreshFromPrefs() {
        exposure = exposure.copy(baseIso = prefs.baseIso)
        recompute()
    }

    fun toggleFrozen() {
        if (frozen != null) {
            frozen = null
            return
        }
        val controller = camera ?: run {
            message = context.getString(R.string.no_camera)
            return
        }
        controller.capture { frame ->
            main.post {
                if (frame == null) {
                    message = context.getString(R.string.save_failed)
                } else {
                    frozen = frame
                }
            }
        }
    }

    /** Saves the frozen frame, or captures a fresh one. */
    fun savePhoto(withLocation: Boolean, onResult: (Uri?) -> Unit) {
        val frame = frozen
        if (frame != null) {
            persist(frame, withLocation, onResult)
            return
        }
        val controller = camera
        if (controller == null) {
            onResult(null)
            return
        }
        controller.capture { captured ->
            main.post {
                if (captured == null) onResult(null) else persist(captured, withLocation, onResult)
            }
        }
    }

    private fun persist(frame: CapturedFrame, withLocation: Boolean, onResult: (Uri?) -> Unit) {
        val stamp = if (prefs.stampSettings) stampLines() else emptyList()
        val location = if (withLocation) lastKnownLocation() else null
        val exif = ExifData(
            aperture = exposure.aperture,
            shutterSeconds = exposure.shutter,
            iso = exposure.iso,
            ev100 = exposure.effectiveEv100,
            location = location,
        )
        worker.execute {
            val uri = FrameSaver.save(context, frame, exif, stamp)
            main.post {
                lastSavedUri = uri
                if (uri != null) {
                    message = context.getString(
                        if (location != null) R.string.save_success else R.string.save_without_location,
                    )
                } else {
                    message = context.getString(R.string.save_failed)
                }
                onResult(uri)
            }
        }
    }

    private fun stampLines(): List<String> {
        val res = context.resources
        val settings = listOf(
            Format.aperture(res, exposure.aperture),
            Format.shutter(res, exposure.shutter),
            Format.iso(res, exposure.iso),
        ).joinToString(" · ")
        val details = buildList {
            exposure.effectiveEv100?.let { add(res.getString(R.string.label_ev) + " " + Format.ev(res, it)) }
            cct?.let { add(Format.cct(res, it)) }
        }.joinToString(" · ")
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        return buildList {
            add(settings)
            if (details.isNotEmpty()) add(details)
            add(date)
        }
    }

    private fun lastKnownLocation(): Location? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return runCatching { manager.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
            ?: runCatching { manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
    }

    private fun onReading(value: CameraReading) {
        reading = value
        value.histogram?.let { histogram = it }
        val meanY = value.meanY
        val meanU = value.meanU
        val meanV = value.meanV
        cct = if (meanY != null && meanU != null && meanV != null) {
            ColorTemp.fromYuv(meanY, meanU, meanV)
        } else {
            null
        }
        if (exposure.mode == MeterMode.CAMERA) recompute()
    }

    private fun onLux(value: Float) {
        lux = value
        if (exposure.mode == MeterMode.AMBIENT) recompute()
    }

    private fun recompute() {
        val ev = measuredEv() ?: return
        exposure = ExposureRules.applyMeasurement(exposure.copy(measuredEv100 = ev), ev)
    }

    private fun measuredEv(): Double? = when (exposure.mode) {
        MeterMode.CAMERA -> reading?.ev100?.let { it + prefs.calibrationEv }
        MeterMode.AMBIENT -> lux?.let { ExposureMath.luxToEv(it.toDouble()) + prefs.calibrationEv }
        MeterMode.MANUAL -> exposure.manualEv100
    }
}
