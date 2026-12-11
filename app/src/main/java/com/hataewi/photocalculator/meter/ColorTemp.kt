package com.hataewi.photocalculator.meter

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Colour temperature estimate from the average colour of a frame.
 *
 * The white balance of a scene is recovered grey-world style: mean Y/U/V is
 * converted to linear RGB, normalised to chromaticity and run through McCamy's
 * approximation of the Planckian locus. This is an estimate with roughly +-300 K
 * accuracy on a phone sensor, which is enough to communicate the cast of the
 * light; it is not a colorimeter.
 */
object ColorTemp {

    fun fromYuv(meanY: Double, meanU: Double, meanV: Double): Int? {
        val y = (meanY / 255.0).coerceIn(0.0, 1.0)
        if (y < 0.03) return null
        val u = (meanU - 128.0) / 255.0
        val v = (meanV - 128.0) / 255.0

        val r = linearize((y + 1.402 * v).coerceIn(0.0, 1.0))
        val g = linearize((y - 0.344136 * u - 0.714136 * v).coerceIn(0.0, 1.0))
        val b = linearize((y + 1.772 * u).coerceIn(0.0, 1.0))
        val sum = r + g + b
        if (sum <= 1e-6) return null
        return fromLinearRgb(r / sum, g / sum, b / sum)
    }

    fun fromLinearRgb(r: Double, g: Double, b: Double): Int? {
        val x = 0.4124 * r + 0.3576 * g + 0.1805 * b
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = 0.0193 * r + 0.1192 * g + 0.9505 * b
        val total = x + y + z
        if (total <= 1e-6) return null
        val cx = x / total
        val cy = y / total
        return fromChromaticity(cx, cy)
    }

    /** McCamy: n = (x - 0.3320) / (0.1858 - y), CCT = 437n^3 + 3601n^2 + 6861n + 5517. */
    fun fromChromaticity(x: Double, y: Double): Int? {
        val denominator = 0.1858 - y
        if (denominator == 0.0) return null
        val n = (x - 0.3320) / denominator
        val cct = 437.0 * n * n * n + 3601.0 * n * n + 6861.0 * n + 5517.0
        val rounded = cct.roundToInt()
        return rounded.takeIf { it in 1500..15000 }
    }

    private fun linearize(value: Double): Double = value.pow(2.2)

    /** Rough daylight/tungsten name for the temperature, used in the UI hint. */
    fun isDaylight(cct: Int): Boolean = cct >= 5000
}
