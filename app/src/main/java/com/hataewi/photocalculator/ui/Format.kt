package com.hataewi.photocalculator.ui

import android.content.res.Resources
import com.hataewi.photocalculator.R
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Locale-aware formatting of the exposure values shown in the UI and stamped on photos. */
object Format {

    fun numberFormat(resources: Resources): NumberFormat {
        val locale = resources.configuration.locales[0]
        return NumberFormat.getNumberInstance(locale).apply {
            maximumFractionDigits = 1
            minimumFractionDigits = 0
        }
    }

    /** f/2.8, f/8, f/11 - one decimal at most, locale separator. */
    fun aperture(resources: Resources, aperture: Float): String =
        resources.getString(R.string.value_aperture, numberFormat(resources).format(aperture))

    /** 1/125 or 2,5 s. */
    fun shutter(resources: Resources, seconds: Double): String {
        if (seconds < 0.4) {
            return resources.getString(R.string.shutter_fraction, (1.0 / seconds).roundToInt())
        }
        return resources.getString(R.string.shutter_seconds, numberFormat(resources).format(seconds))
    }

    fun iso(resources: Resources, iso: Int): String =
        resources.getString(R.string.value_iso, iso)

    /** Wheel label for the aperture: just the number, as on a lens ring. */
    fun apertureWheel(resources: Resources, aperture: Float): String =
        numberFormat(resources).format(aperture)

    /** Wheel label for the shutter: 1/125 or 2" (the quote marks whole seconds). */
    fun shutterWheel(resources: Resources, seconds: Double): String {
        if (seconds < 0.4) return "1/" + (1.0 / seconds).roundToInt()
        return numberFormat(resources).format(seconds) + "\""
    }

    fun ev(resources: Resources, value: Double): String =
        numberFormat(resources).format(value)

    fun cct(resources: Resources, kelvin: Int?): String =
        kelvin?.let { resources.getString(R.string.cct_value, it) } ?: "—"
}
