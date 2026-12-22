package com.hataewi.photocalculator.settings

import android.content.Context

/** Small, dependency-free preference store. */
class AppPrefs(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** One of [LANGUAGES]; "system" means "follow the device locale". */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, null) ?: DEFAULT_LANGUAGE
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, value).apply()
        }

    /** True once the first-run language has been written. */
    val languageInitialised: Boolean
        get() = prefs.contains(KEY_LANGUAGE)

    /** Fixed offset applied to the measured EV, in stops. */
    var calibrationEv: Float
        get() = prefs.getFloat(KEY_CALIBRATION, 0f)
        set(value) {
            prefs.edit().putFloat(KEY_CALIBRATION, value).apply()
        }

    /** ISO the app starts with; a change applies on the next launch. */
    var baseIso: Int
        get() = prefs.getInt(KEY_BASE_ISO, 100)
        set(value) {
            prefs.edit().putInt(KEY_BASE_ISO, value).apply()
        }

    /** Burn the exposure parameters into the saved JPEG. */
    var stampSettings: Boolean
        get() = prefs.getBoolean(KEY_STAMP, false)
        set(value) {
            prefs.edit().putBoolean(KEY_STAMP, value).apply()
        }

    /** True once the user has been asked for the location permission. */
    var locationAsked: Boolean
        get() = prefs.getBoolean(KEY_LOCATION_ASKED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LOCATION_ASKED, value).apply()
        }

    companion object {
        const val DEFAULT_LANGUAGE = "en"
        const val SYSTEM_LANGUAGE = "system"

        /** Language picker order; the values double as BCP-47 tags. */
        val LANGUAGES = listOf(SYSTEM_LANGUAGE, "en", "ru", "fr", "es", "de")

        private const val FILE = "photo_calculator"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_CALIBRATION = "calibration_ev"
        private const val KEY_BASE_ISO = "base_iso"
        private const val KEY_STAMP = "stamp_settings"
        private const val KEY_LOCATION_ASKED = "location_asked"
    }
}
