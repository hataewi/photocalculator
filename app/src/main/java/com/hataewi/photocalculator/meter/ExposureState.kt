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
 * other two keep the values the user set. [recency] remembers the order in which
 * the drums were last touched: when the free drum is turned, the drum that has not
 * been turned for the longest time takes over the free slot - the same way a
 * mechanical exposure calculator rotates its discs.
 */
data class ExposureState(
    val aperture: Float = 2.8f,
    val shutter: Double = 1.0 / 125.0,
    val iso: Int = 100,
    val freeParam: Param = Param.SHUTTER,
    /** Most recently touched first; always contains all three parameters. */
    val recency: List<Param> = listOf(Param.APERTURE, Param.ISO, Param.SHUTTER),
    val mode: MeterMode = MeterMode.CAMERA,
    val measuredEv100: Double? = null,
    val manualEv100: Double = 12.0,
    val outOfRange: Boolean = false,
) {
    /** The two drums that hold user values. */
    val locked: Set<Param>
        get() = Param.values().toSet() - freeParam

    /** The value currently shown by the computed drum. */
    val freeValue: Any
        get() = when (freeParam) {
            Param.SHUTTER -> shutter
            Param.APERTURE -> aperture
            Param.ISO -> iso
        }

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

    /**
     * The user put a finger on [param]. A computed drum becomes fixed immediately,
     * even before the value changes, and the drum that has not been turned for the
     * longest time starts being computed.
     */
    fun touched(param: Param): ExposureState {
        val order = touchedOrder(param)
        val wasFree = freeParam == param
        return if (wasFree) copy(freeParam = order.last(), recency = order) else copy(recency = order)
    }

    /** Hand the free slot to [param]; the drum that was free becomes fixed. */
    fun selectFree(param: Param): ExposureState =
        if (freeParam == param) {
            this
        } else {
            copy(freeParam = param, recency = touchedOrder(param))
        }

    /**
     * Changing the measuring mode keeps the drum layout and the values the user
     * set; only the measurement itself is dropped, so the next reading of the new
     * source drives the computed drum.
     */
    fun withMode(mode: MeterMode): ExposureState =
        copy(mode = mode, measuredEv100 = null)

    /**
     * Turning [param] fixes it at the chosen value. If it was the free drum, the
     * least recently turned drum takes over the free slot.
     */
    private inline fun rotated(param: Param, update: ExposureState.() -> ExposureState): ExposureState {
        val wasFree = freeParam == param
        val updated = update()
        val order = touchedOrder(param)
        return if (wasFree) updated.copy(freeParam = order.last(), recency = order) else updated.copy(recency = order)
    }

    private fun touchedOrder(param: Param): List<Param> = listOf(param) + recency.filter { it != param }

    companion object {
        val DEFAULT_RECENCY = listOf(Param.APERTURE, Param.ISO, Param.SHUTTER)
    }
}

/**
 * The single place where the free parameter is recomputed. Pure functions, so the
 * whole behaviour is unit-testable without Android.
 */
object ExposureRules {

    /**
     * True when [solved] differs from [previous] in anything except the measured EV.
     * The out-of-range flag counts: it can flip while the computed drum stays on the
     * same end stop, and the badge has to follow.
     */
    fun settingChanged(previous: ExposureState, solved: ExposureState): Boolean =
        previous.freeParam != solved.freeParam ||
            previous.freeValue != solved.freeValue ||
            previous.outOfRange != solved.outOfRange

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
