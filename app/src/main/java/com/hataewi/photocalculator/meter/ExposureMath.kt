package com.hataewi.photocalculator.meter

import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Exposure arithmetic in "EV at ISO 100" units.
 *
 * EV100 = log2(N^2 / t) - log2(ISO / 100)
 *
 * Everything in the app - the live meter, the parameter solver and the frame
 * simulator - is expressed through this single quantity.
 */
object ExposureMath {

    fun ev100(aperture: Double, shutterSeconds: Double, iso: Int): Double {
        require(aperture > 0.0 && shutterSeconds > 0.0 && iso > 0) { "non-positive exposure parameter" }
        return log2(aperture * aperture / shutterSeconds) - log2(iso / 100.0)
    }

    fun shutterFor(ev100: Double, aperture: Double, iso: Int): Double =
        aperture * aperture * 100.0 / (iso * 2.0.pow(ev100))

    fun apertureFor(ev100: Double, shutterSeconds: Double, iso: Int): Double =
        sqrt(shutterSeconds * iso * 2.0.pow(ev100) / 100.0)

    fun isoFor(ev100: Double, aperture: Double, shutterSeconds: Double): Int =
        (100.0 * aperture * aperture / (shutterSeconds * 2.0.pow(ev100))).roundToInt()

    /** Illuminance of an 18% grey card, the classic "EV = log2(lux / 2.5)". */
    fun luxToEv(lux: Double): Double = log2(lux.coerceAtLeast(0.001) / 2.5)

    fun evToLux(ev: Double): Double = 2.5 * 2.0.pow(ev)

    /**
     * Fallback when the camera exposes no AE result: estimate the scene EV from
     * the mean sRGB luma of the frame. A mid-grey card (18%) rendered at the
     * meter's reference point maps to EV 12, which is the usual reflected-light
     * calibration and can be trimmed by the user in settings.
     */
    fun luminanceToEv(meanLuma: Double): Double {
        val linear = (meanLuma.coerceIn(1.0, 255.0) / 255.0).pow(2.2)
        return log2(linear / 0.18) + 12.0
    }

    /**
     * Signed exposure error of the chosen settings relative to the scene, in EV.
     * Positive means the settings let in more light than the scene needs
     * (overexposed, so the simulated frame gets brighter).
     */
    fun deviation(ev100: Double, aperture: Double, shutterSeconds: Double, iso: Int): Double =
        ev100 - ev100(aperture, shutterSeconds, iso)
}
