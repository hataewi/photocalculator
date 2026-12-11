package com.hataewi.photocalculator.meter

/** Which of the three exposure parameters the user pinned. */
enum class Param { APERTURE, SHUTTER, ISO }

/** Where the scene EV comes from. */
enum class MeterMode { CAMERA, AMBIENT, MANUAL }

/** Immutable exposure state: the three parameters, the pins and the measurement. */
data class ExposureState(
    val aperture: Float = 2.8f,
    val shutter: Double = 1.0 / 125.0,
    val iso: Int = 100,
    val locked: Set<Param> = emptySet(),
    val mode: MeterMode = MeterMode.CAMERA,
    val baseIso: Int = 100,
    val measuredEv100: Double? = null,
    val manualEv100: Double = 12.0,
    val outOfRange: Boolean = false,
) {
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
        get() = deviationEv?.let { kotlin.math.abs(it) < 0.17 } == true

    fun withMode(mode: MeterMode): ExposureState =
        copy(mode = mode, locked = emptySet(), measuredEv100 = null)
}

/**
 * The single place where the three parameters are recomputed. Pure functions, so
 * the whole behaviour is unit-testable without Android.
 */
object ExposureRules {

    private const val CLAMP_TOLERANCE = 0.02

    fun applyMeasurement(state: ExposureState, ev100: Double?): ExposureState {
        if (ev100 == null) return state
        // All three parameters pinned: nothing to solve, the deviation tells the story.
        if (state.locked.size >= 3) return state.copy(outOfRange = false)
        val solved = when {
            state.locked.size >= 2 -> solveFromTwoLocks(state, ev100)
            else -> solveAuto(state, ev100)
        }
        return solved
    }

    /** Two parameters pinned, the third is forced to match the scene. */
    private fun solveFromTwoLocks(state: ExposureState, ev: Double): ExposureState {
        var aperture = state.aperture
        var shutter = state.shutter
        var iso = state.iso
        var outOfRange = false

        when {
            Param.APERTURE in state.locked && Param.ISO in state.locked -> {
                val raw = ExposureMath.shutterFor(ev, aperture.toDouble(), iso)
                outOfRange = raw < Stops.minShutter || raw > Stops.maxShutter
                shutter = Stops.closestShutter(raw)
            }
            Param.APERTURE in state.locked && Param.SHUTTER in state.locked -> {
                val raw = ExposureMath.isoFor(ev, aperture.toDouble(), shutter)
                outOfRange = raw < Stops.minIso || raw > Stops.maxIso
                iso = Stops.closestIso(raw.coerceIn(Stops.minIso, Stops.maxIso))
            }
            Param.SHUTTER in state.locked && Param.ISO in state.locked -> {
                val raw = ExposureMath.apertureFor(ev, shutter, iso)
                outOfRange = raw < Stops.minAperture || raw > Stops.maxAperture
                aperture = Stops.closestAperture(raw.coerceIn(Stops.minAperture.toDouble(), Stops.maxAperture.toDouble()))
            }
        }
        return state.copy(aperture = aperture, shutter = shutter, iso = iso, outOfRange = outOfRange)
    }

    /** At most one pin: solve for the remaining parameters and walk ISO when the shutter does not fit. */
    private fun solveAuto(state: ExposureState, ev: Double): ExposureState {
        val aperture = state.aperture
        var iso = if (Param.ISO in state.locked) state.iso else Stops.closestIso(state.baseIso)
        val isoLocked = Param.ISO in state.locked

        // A pinned shutter means "this is the look I want": solve ISO against it instead
        // of overwriting the user's choice on the next meter update.
        if (Param.SHUTTER in state.locked) {
            val rawIso = ExposureMath.isoFor(ev, aperture.toDouble(), state.shutter)
            val outOfRange = rawIso < Stops.minIso || rawIso > Stops.maxIso
            return state.copy(
                iso = Stops.closestIso(rawIso.coerceIn(Stops.minIso, Stops.maxIso)),
                outOfRange = outOfRange,
            )
        }

        var shutter = ExposureMath.shutterFor(ev, aperture.toDouble(), iso)
        var guard = 0
        while (shutter > Stops.maxShutter && !isoLocked && guard++ < Stops.isos.size) {
            if (iso >= Stops.maxIso) break
            iso = Stops.nextIso(iso, up = true)
            shutter = ExposureMath.shutterFor(ev, aperture.toDouble(), iso)
        }
        while (shutter < Stops.minShutter && !isoLocked && guard++ < Stops.isos.size * 2) {
            if (iso <= Stops.minIso) break
            iso = Stops.nextIso(iso, up = false)
            shutter = ExposureMath.shutterFor(ev, aperture.toDouble(), iso)
        }

        val outOfRange = shutter < Stops.minShutter || shutter > Stops.maxShutter
        return state.copy(
            iso = iso,
            shutter = Stops.closestShutter(shutter),
            outOfRange = outOfRange,
        )
    }

    /**
     * Manual plus/minus on a parameter: the value snaps to a stop and gets pinned.
     * [up] means "more exposure" for every parameter, so for the aperture it opens
     * the iris (a smaller f-number) instead of closing it.
     */
    fun step(state: ExposureState, param: Param, up: Boolean): ExposureState {
        val stepped = when (param) {
            Param.APERTURE -> state.copy(
                aperture = Stops.nextAperture(state.aperture, up = !up),
                locked = state.locked + Param.APERTURE,
            )
            Param.SHUTTER -> state.copy(
                shutter = Stops.nextShutter(state.shutter, up),
                locked = state.locked + Param.SHUTTER,
            )
            Param.ISO -> state.copy(
                iso = Stops.nextIso(state.iso, up),
                locked = state.locked + Param.ISO,
            )
        }
        val ev = stepped.effectiveEv100 ?: return stepped
        return when {
            stepped.locked.size >= 2 -> solveFromTwoLocks(stepped, ev)
            else -> stepped
        }
    }

    fun toggleLock(state: ExposureState, param: Param): ExposureState {
        val locked = if (param in state.locked) state.locked - param else state.locked + param
        val updated = state.copy(locked = locked)
        val ev = updated.effectiveEv100 ?: return updated
        return if (locked.size >= 2) solveFromTwoLocks(updated, ev) else updated
    }

    /** Value outside the physical scale, e.g. a 10 s exposure at ISO 100 in daylight. */
    fun isOutOfRange(state: ExposureState): Boolean {
        val ev = state.effectiveEv100 ?: return false
        val required = ExposureMath.shutterFor(ev, state.aperture.toDouble(), state.iso)
        return required < Stops.minShutter * (1.0 - CLAMP_TOLERANCE) ||
            required > Stops.maxShutter * (1.0 + CLAMP_TOLERANCE)
    }
}
