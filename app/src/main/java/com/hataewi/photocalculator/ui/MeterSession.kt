package com.hataewi.photocalculator.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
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
import com.hataewi.photocalculator.meter.Stops
import com.hataewi.photocalculator.settings.AppPrefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Where the current reading comes from, for the small label under the EV value. */
enum class MeterSource { NONE, AE, LUMA }

/**
 * Owns everything that survives recomposition: the camera pipeline, the light
 * sensor, the current exposure state and the frozen frame.
 */
class MeterSession(
    private val context: Context,
    private val prefs: AppPrefs,
) {

    var exposure by mutableStateOf(ExposureState(iso = Stops.closestIso(prefs.baseIso)))
        private set

    /** Only changes when the source changes, so the label does not recompose per frame. */
    var source by mutableStateOf(MeterSource.NONE)
        private set

    var cct by mutableStateOf<Int?>(null)
        private set

    var histogram by mutableStateOf(IntArray(0))
        private set

    var lux by mutableStateOf<Float?>(null)
        private set

    var cameraError by mutableStateOf<String?>(null)

    /** True while the front camera is in use. */
    var frontCamera by mutableStateOf(false)
        private set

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
    private var smoothedEv: Double? = null
    private var lastReading: CameraReading? = null
    private var lastReportedEv: Double? = null

    fun attach(previewView: PreviewView, lifecycleOwner: LifecycleOwner) {
        if (camera != null) return
        lastPreview = previewView
        lastOwner = lifecycleOwner

        val controller = CameraController(context, lifecycleOwner, previewView)
        controller.onReading = { value -> main.post { onReading(value) } }
        controller.onError = { error -> main.post { cameraError = error } }
        controller.onDeviceAperture = { aperture ->
            main.post {
                if (!apertureApplied) {
                    apertureApplied = true
                    exposure = exposure.copy(
                        aperture = Stops.closestAperture(aperture.toDouble()),
                    )
                    recompute(force = true)
                }
            }
        }
        controller.onLensChanged = { front -> main.post { frontCamera = front } }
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

    /** Releases everything this session owns; call it when the screen goes away. */
    fun dispose() {
        detach()
        main.removeCallbacksAndMessages(null)
        worker.shutdown()
    }

    /** Restarts the pipeline after a camera error. */
    fun retryCamera() {
        val preview = lastPreview ?: return
        val owner = lastOwner ?: return
        cameraError = null
        detach()
        attach(preview, owner)
    }

    /** Flips between the back and the front camera. */
    fun toggleCamera() {
        cameraError = null
        // The other lens has its own aperture; pick it up when the new camera binds.
        apertureApplied = false
        camera?.switchLens()
    }

    fun dismissMessage() {
        message = null
    }

    fun setMode(mode: MeterMode) {
        if (exposure.mode == mode) return
        cameraError = null
        // Manual mode starts from the EV that was just measured, so switching to it
        // does not jump the computed drum to an unrelated value.
        val manualSeed = if (mode == MeterMode.MANUAL) {
            exposure.measuredEv100 ?: exposure.manualEv100
        } else {
            exposure.manualEv100
        }
        exposure = exposure.withMode(mode).copy(manualEv100 = manualSeed)
        smoothedEv = null
        recompute(force = true)
    }

    /** Tapping a header hands the free slot to that drum. */
    fun selectFree(param: Param) {
        exposure = exposure.selectFree(param)
        recompute(force = true)
    }

    /**
     * A finger touched a drum. If it was the computed drum, it becomes fixed at once
     * and the least recently turned drum starts being computed.
     */
    fun touchDrum(param: Param) {
        val wasFree = exposure.freeParam == param
        exposure = exposure.touched(param)
        if (wasFree) recompute(force = true)
    }

    /**
     * Turning a drum fixes it at the chosen value. If it was the free drum, the
     * drum turned before it takes over the free slot and spins to the new value.
     */
    fun setAperture(value: Float) = rotate(exposure.withAperture(value))

    fun setShutter(value: Double) = rotate(exposure.withShutter(value))

    fun setIso(value: Int) = rotate(exposure.withIso(value))

    /** Applies a drum change and re-solves the computed drum for the current measurement. */
    private fun rotate(updated: ExposureState) {
        val ev = updated.effectiveEv100
        exposure = if (ev != null) ExposureRules.applyMeasurement(updated, ev) else updated
    }

    fun setManualEv(value: Double) {
        exposure = exposure.copy(manualEv100 = value, mode = MeterMode.MANUAL)
        recompute(force = true)
    }

    fun refreshFromPrefs() {
        recompute(force = true)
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
                if (captured == null) {
                    message = context.getString(R.string.save_failed)
                    onResult(null)
                } else {
                    persist(captured, withLocation, onResult)
                }
            }
        }
    }

    private fun persist(frame: CapturedFrame, withLocation: Boolean, onResult: (Uri?) -> Unit) {
        val stamp = if (prefs.stampSettings) stampLines() else emptyList()
        resolveLocation(withLocation) { location ->
            val exif = ExifData(
                aperture = exposure.aperture,
                shutterSeconds = exposure.shutter,
                iso = exposure.iso,
                ev100 = exposure.effectiveEv100,
                location = location,
            )
            if (worker.isShutdown) {
                // The screen went away while the location fix was pending.
                onResult(null)
            } else {
                worker.execute {
                    val uri = FrameSaver.save(context, frame, exif, stamp)
                    main.post {
                        lastSavedUri = uri
                        message = when {
                            uri == null -> context.getString(R.string.save_failed)
                            location != null -> context.getString(R.string.save_success)
                            else -> context.getString(R.string.save_without_location)
                        }
                        onResult(uri)
                    }
                }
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

    /**
     * A saved photo should carry a position even when the phone has no recent fix:
     * try the cached position first, then ask for a single fix with a short timeout
     * so saving never blocks on GPS.
     */
    @SuppressLint("MissingPermission") // guarded by hasLocationPermission()
    private fun resolveLocation(requested: Boolean, onResult: (Location?) -> Unit) {
        if (!requested || !hasLocationPermission(context)) {
            onResult(null)
            return
        }
        val cached = lastKnownLocation()
        if (cached != null) {
            onResult(cached)
            return
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            onResult(null)
            return
        }

        var finished = false
        val signal = CancellationSignal()
        val finish: (Location?) -> Unit = { location ->
            if (!finished) {
                finished = true
                onResult(location)
            }
        }
        runCatching {
            LocationManagerCompat.getCurrentLocation(
                manager,
                LocationManager.NETWORK_PROVIDER,
                signal,
                ContextCompat.getMainExecutor(context),
            ) { location -> finish(location) }
        }.onFailure { finish(null) }
        main.postDelayed(
            {
                signal.cancel()
                finish(null)
            },
            LOCATION_TIMEOUT_MS,
        )
    }

    @SuppressLint("MissingPermission") // guarded by hasLocationPermission()
    private fun lastKnownLocation(): Location? {
        if (!hasLocationPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return runCatching { manager.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
            ?: runCatching { manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
    }

    private fun onReading(value: CameraReading) {
        lastReading = value
        value.histogram?.let { histogram = it }
        val meanY = value.meanY
        val meanU = value.meanU
        val meanV = value.meanV
        cct = if (meanY != null && meanU != null && meanV != null) {
            ColorTemp.fromYuv(meanY, meanU, meanV)
        } else {
            null
        }
        source = when {
            value.ev100 == null -> MeterSource.NONE
            value.fromAe -> MeterSource.AE
            else -> MeterSource.LUMA
        }
        if (exposure.mode == MeterMode.CAMERA) recompute()
    }

    private fun onLux(value: Float) {
        lux = value
        if (exposure.mode == MeterMode.AMBIENT) recompute()
    }

    private fun recompute(force: Boolean = false) {
        val raw = measuredEv() ?: return
        // Only the camera stream needs smoothing; the light sensor is already
        // median-filtered and updates rarely, so its value is applied as is.
        val instant = force || exposure.mode != MeterMode.CAMERA
        val previous = smoothedEv
        val ev = if (instant || previous == null) raw else previous + (raw - previous) * SMOOTHING
        smoothedEv = ev

        // Report EV at 0.02 EV granularity and only rebuild the state object when
        // something actually changed - recomposition is the expensive part here.
        val reported = (ev * 50.0).roundToInt() / 50.0
        val solved = ExposureRules.applyMeasurement(exposure.copy(measuredEv100 = reported), reported)
        // The flag is part of the change test: it can flip while the clamped value
        // stays on the same end stop.
        val changed = ExposureRules.settingChanged(exposure, solved)
        val evChanged = lastReportedEv != reported
        if (!instant && !changed && !evChanged) return

        lastReportedEv = reported
        exposure = if (instant || changed) solved else exposure.copy(measuredEv100 = reported)
    }

    private fun measuredEv(): Double? = when (exposure.mode) {
        MeterMode.CAMERA -> lastReading?.ev100?.let { it + prefs.calibrationEv }
        MeterMode.AMBIENT -> lux?.takeIf { it > 0.5f }
            ?.let { ExposureMath.luxToEv(it.toDouble()) + prefs.calibrationEv }
        MeterMode.MANUAL -> exposure.manualEv100
    }

    private companion object {
        const val SMOOTHING = 0.3
        const val LOCATION_TIMEOUT_MS = 4000L
    }
}

/**
 * True when the user allowed precise or approximate location. On Android 12+ the
 * permission dialog lets people pick "Approximate", which grants only the coarse
 * permission; that is still enough for a network-based position in the EXIF.
 */
internal fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
