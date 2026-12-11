package com.hataewi.photocalculator.meter

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Standard 1/3-stop photographic scales shared by the UI wheels, the
 * auto-selection and the exposure solver.
 *
 * The values are the ones printed on real cameras (f/1.4, 1/125, ISO 400), not
 * exact powers of two, so what the meter shows is what a lens ring shows. The
 * deviation from a perfect 1/3 stop is below 0.1 EV everywhere.
 */
object Stops {

    val apertures: List<Float> = listOf(
        1.0f, 1.1f, 1.2f, 1.4f, 1.6f, 1.8f, 2.0f, 2.2f, 2.5f, 2.8f,
        3.2f, 3.5f, 4.0f, 4.5f, 5.0f, 5.6f, 6.3f, 7.1f, 8.0f, 9.0f,
        10f, 11f, 13f, 14f, 16f, 18f, 20f, 22f, 25f, 29f,
        32f, 36f, 40f, 45f, 51f, 57f, 64f,
    )

    val shutters: List<Double> = listOf(
        1.0 / 8000, 1.0 / 6400, 1.0 / 5000, 1.0 / 4000, 1.0 / 3200,
        1.0 / 2500, 1.0 / 2000, 1.0 / 1600, 1.0 / 1250, 1.0 / 1000,
        1.0 / 800, 1.0 / 640, 1.0 / 500, 1.0 / 400, 1.0 / 320,
        1.0 / 250, 1.0 / 200, 1.0 / 160, 1.0 / 125, 1.0 / 100,
        1.0 / 80, 1.0 / 60, 1.0 / 50, 1.0 / 40, 1.0 / 30,
        1.0 / 25, 1.0 / 20, 1.0 / 15, 1.0 / 13, 1.0 / 10,
        1.0 / 8, 1.0 / 6, 1.0 / 5, 1.0 / 4, 1.0 / 3,
        0.4, 0.5, 0.6, 0.8, 1.0,
        1.3, 1.6, 2.0, 2.5, 3.2,
        4.0, 5.0, 6.0, 8.0, 10.0,
        13.0, 15.0, 20.0, 25.0, 30.0,
    )

    val isos: List<Int> = listOf(
        25, 32, 40, 50, 64, 80, 100, 125, 160, 200,
        250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000,
        2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800, 16000, 20000,
        25600, 32000, 40000, 51200,
    )

    val minShutter: Double get() = shutters.first()
    val maxShutter: Double get() = shutters.last()
    val minAperture: Float get() = apertures.first()
    val maxAperture: Float get() = apertures.last()
    val minIso: Int get() = isos.first()
    val maxIso: Int get() = isos.last()

    /** Nearest stop measured in log space, so 2.9 -> 2.8 and 1/390 -> 1/400. */
    fun closestAperture(target: Double): Float =
        apertures.minBy { abs(ln(it.toDouble() / target.coerceAtLeast(0.001))) }

    fun closestShutter(target: Double): Double {
        val clamped = target.coerceIn(minShutter, maxShutter)
        return shutters.minBy { abs(ln(it / clamped)) }
    }

    fun closestIso(target: Int): Int =
        isos.minBy { abs(ln(it.toDouble() / target.coerceAtLeast(1))) }

    fun nextAperture(current: Float, up: Boolean): Float {
        val index = apertures.indexOf(current).takeIf { it >= 0 }
            ?: apertures.indexOf(closestAperture(current.toDouble())).coerceAtLeast(0)
        return apertures[(index + if (up) 1 else -1).coerceIn(0, apertures.lastIndex)]
    }

    fun nextShutter(current: Double, up: Boolean): Double {
        val index = shutters.indexOf(current).takeIf { it >= 0 }
            ?: shutters.indexOf(closestShutter(current)).coerceAtLeast(0)
        return shutters[(index + if (up) 1 else -1).coerceIn(0, shutters.lastIndex)]
    }

    fun nextIso(current: Int, up: Boolean): Int {
        val index = isos.indexOf(current).takeIf { it >= 0 }
            ?: isos.indexOf(closestIso(current)).coerceAtLeast(0)
        return isos[(index + if (up) 1 else -1).coerceIn(0, isos.lastIndex)]
    }

    /** Kept for the auto-selection loop: the ideal 1/3-stop ladder in log space. */
    fun shutterLadder(): List<Double> = (-39..15).map { k -> 2.0.pow(k / 3.0) }

    fun apertureLabel(aperture: Float): String {
        val rounded = (aperture * 10f).roundToInt() / 10f
        return if (abs(rounded - rounded.roundToInt()) < 0.05f) {
            rounded.roundToInt().toString()
        } else {
            String.format(java.util.Locale.US, "%.1f", rounded)
        }
    }
}
