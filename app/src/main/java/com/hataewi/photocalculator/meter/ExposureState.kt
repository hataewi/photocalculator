package com.hataewi.photocalculator.meter

import kotlin.math.abs

/** Which of the three exposure parameters the user pinned. */
enum class Param { APERTURE, SHUTTER, ISO }

/** Where the scene EV comes from. */
enum class MeterMode { CAMERA, AMBIENT, MANUAL }

/**
 * Immutable exposure state.
 *
 * Exactly one parameter is [freeParam] and gets solved from the measured EV; the
 * other two keep the values the user set. [lastRotated] remembers which drum the
 * user touched most recently, so that turning the free drum hands the free slot
 * back to the previous one - the same way a mechanical exposure calculator
 * rotates its discs.
 */
data class ExposureState(
    val aperture: Float = 2.8f,
    val shutter: Double = 1.0 / 125.0,
    val iso: Int = 100,
    val freeParam: Param = Param.SHUTTER,
    val lastRotated: Param = Param.ISO,
    val mode: MeterMode = MeterMode.CAMERA,
    val baseIso: Int = 100,
    val measuredEv100: Double? = null,
    val manualEv100: Double = 12.0,
    val outOfRange: Boolean = false,
) {
    /** The two drums that hold user values. */
    val locked: Set<Param>
        get() = Param.values().toSet() - freeParam

    /** EV the app works with right now. */
    val effectiveEv100: Double?
        get() = when (mode) {
            MeterMode.MANUAL -> manualEv100
            else -> measuredEv100
        }

    /** How far the chosen settings are from the scene, in EV (+1 = one stop over). */
    val deviationEv: Double?
        get() {
            val ev = effectiveEv100 ?: return null
            return ExposureMath.deviation(ev, aperture.toDouble(), shutter, iso)
        }

    val isBalanced: Boolean
        get() = deviationEv?.let { abs(it) < 0.17 } == true

    fun withAperture(value: Float): ExposureState = rotated(Param.APERTURE) { copy(aperture = value) }

    fun withShutter(value: Double): ExposureState = rotated(Param.SHUTTER) { copy(shutter = value) }

    fun withIso(value: Int): ExposureState = rotated(Param.ISO) { copy(iso = value) }

    /** Hand the free slot to [param]; the drum that was free becomes fixed. */
    fun selectFree(param: Param): ExposureState =
        if (freeParam == param) {
            this
        } else {
            copy(freeParam = param, lastRotated = freeParam)
        }

    fun withMode(mode: MeterMode): ExposureState =
        copy(
            mode = mode,
            freeParam = Param.SHUTTER,
            lastRotated = Param.ISO,
            measuredEv100 = null,
        )

    /**
     * Turning [param] fixes it at the chosen value. If it was the free drum, the
     * drum touched before it takes over the free slot.
     */
    private inline fun rotated(param: Param, update: ExposureState.() -> ExposureState): ExposureState {
        val wasFree = freeParam == param
        val updated = update()
        if (!wasFree) return updated.copy(lastRotated = param)

        val newFree = if (lastRotated == param) {
            locked.firstOrNull { it != param } ?: Param.SHUTTER
        } else {
            lastRotated
        }
        return updated.copy(freeParam = newFree, lastRotated = param)
    }
}

/**
 * The single place where the free parameter is recomputed. Pure functions, so the
 * whole behaviour is unit-testable without Android.
 */
object ExposureRules {

    fun applyMeasurement(state: ExposureState, ev100: Double?): ExposureState {
        if (ev100 == null) return state
        return when (state.freeParam) {
            Param.SHUTTER -> solveShutter(state, ev100)
            Param.APERTURE -> solveAperture(state, ev100)
            Param.ISO -> solveIso(state, ev100)
        }
    }

    private fun solveShutter(state: ExposureState, ev: Double): ExposureState {
        val raw = ExposureMath.shutterFor(ev, state.aperture.toDouble(), state.iso)
        val outOfRange = raw < Stops.minShutter || raw > Stops.maxShutter
        return state.copy(shutter = Stops.closestShutter(raw), outOfRange = outOfRange)
    }

    private fun solveAperture(state: ExposureState, ev: Double): ExposureState {
        val raw = ExposureMath.apertureFor(ev, state.shutter, state.iso)
        val clamped = raw.coerceIn(Stops.minAperture.toDouble(), Stops.maxAperture.toDouble())
        val outOfRange = raw < Stops.minAperture || raw > Stops.maxAperture
        return state.copy(aperture = Stops.closestAperture(clamped), outOfRange = outOfRange)
    }

    private fun solveIso(state: ExposureState, ev: Double): ExposureState {
        val raw = ExposureMath.isoFor(ev, state.aperture.toDouble(), state.shutter)
        val outOfRange = raw < Stops.minIso || raw > Stops.maxIso
        return state.copy(
            iso = Stops.closestIso(raw.coerceIn(Stops.minIso, Stops.maxIso)),
            outOfRange = outOfRange,
        )
    }
}
