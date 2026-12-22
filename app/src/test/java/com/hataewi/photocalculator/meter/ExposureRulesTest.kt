package com.hataewi.photocalculator.meter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ExposureRulesTest {

    private val base = ExposureState(aperture = 2.8f, shutter = 1.0 / 125.0, iso = 100)

    @Test
    fun `the free shutter is computed from the other two`() {
        val state = ExposureRules.applyMeasurement(base, 12.0).copy(measuredEv100 = 12.0)
        assertEquals(Param.SHUTTER, state.freeParam)
        assertEquals(2.8f, state.aperture, 1e-6f)
        assertEquals(100, state.iso)
        assertTrue(abs(state.deviationEv!!) < 0.2)
        assertFalse(state.outOfRange)
    }

    @Test
    fun `turning the free shutter fixes it and frees the least recently turned drum`() {
        val turned = base.withShutter(1.0 / 250.0)
        assertEquals(Param.ISO, turned.freeParam)
        assertEquals(listOf(Param.SHUTTER, Param.APERTURE, Param.ISO), turned.recency)

        val solved = ExposureRules.applyMeasurement(turned, 12.0).copy(measuredEv100 = 12.0)
        assertEquals(1.0 / 250.0, solved.shutter, 1e-9)
        // ISO drops one stop (50) to keep the exposure with that shutter.
        assertEquals(50, solved.iso)
        assertTrue(abs(solved.deviationEv!!) < 0.2)
    }

    @Test
    fun `turning a fixed drum keeps the free drum free`() {
        val turned = base.withAperture(8f)
        assertEquals(Param.SHUTTER, turned.freeParam)
        assertEquals(Param.APERTURE, turned.recency.first())

        val solved = ExposureRules.applyMeasurement(turned, 12.0).copy(measuredEv100 = 12.0)
        assertEquals(8f, solved.aperture, 1e-6f)
        assertTrue(abs(solved.deviationEv!!) < 0.2)
    }

    @Test
    fun `touching the computed drum fixes it immediately`() {
        val touched = base.touched(Param.SHUTTER)
        assertEquals(1.0 / 125.0, touched.shutter, 1e-9)
        assertEquals(Param.ISO, touched.freeParam)
        assertEquals(listOf(Param.SHUTTER, Param.APERTURE, Param.ISO), touched.recency)
    }

    @Test
    fun `touching a fixed drum only updates the rotation history`() {
        val touched = base.touched(Param.APERTURE)
        assertEquals(Param.SHUTTER, touched.freeParam)
        assertEquals(listOf(Param.APERTURE, Param.ISO, Param.SHUTTER), touched.recency)
    }

    @Test
    fun `selecting a drum hands it the free slot`() {
        val state = base.selectFree(Param.ISO)
        assertEquals(Param.ISO, state.freeParam)
        assertEquals(listOf(Param.ISO, Param.APERTURE, Param.SHUTTER), state.recency)

        val solved = ExposureRules.applyMeasurement(state, 12.0).copy(measuredEv100 = 12.0)
        assertEquals(1.0 / 125.0, solved.shutter, 1e-9)
        assertEquals(2.8f, solved.aperture, 1e-6f)
        assertTrue(abs(solved.deviationEv!!) < 0.2)
    }

    @Test
    fun `the free slot goes to the drum untouched for the longest time`() {
        val afterShutter = base.withShutter(1.0 / 250.0)
        assertEquals(Param.ISO, afterShutter.freeParam)

        val afterIso = afterShutter.withIso(400)
        assertEquals(Param.APERTURE, afterIso.freeParam)

        val afterAperture = afterIso.withAperture(2.0f)
        assertEquals(Param.SHUTTER, afterAperture.freeParam)
    }

    @Test
    fun `impossible exposure is flagged`() {
        val state = ExposureRules.applyMeasurement(base, 20.0)
        assertTrue(state.outOfRange)
        assertEquals(Stops.minShutter, state.shutter, 1e-12)
    }

    @Test
    fun `out of range flag clears while the computed drum stays on the same end stop`() {
        val beyond = ExposureRules.applyMeasurement(base, 16.0)
        assertTrue(beyond.outOfRange)
        assertEquals(Stops.minShutter, beyond.shutter, 1e-12)
        // 15.83 EV needs about 1/7400 s: inside the scale, but still closest to 1/8000.
        val back = ExposureRules.applyMeasurement(beyond, 15.83)
        assertFalse(back.outOfRange)
        assertEquals(beyond.shutter, back.shutter, 0.0)
        assertTrue(ExposureRules.settingChanged(beyond, back))
    }

    @Test
    fun `out of range flag appears without the computed drum moving`() {
        val inside = ExposureRules.applyMeasurement(base, 15.83)
        assertFalse(inside.outOfRange)
        val beyond = ExposureRules.applyMeasurement(inside, 16.0)
        assertTrue(beyond.outOfRange)
        assertEquals(inside.shutter, beyond.shutter, 0.0)
        assertTrue(ExposureRules.settingChanged(inside, beyond))
    }

    @Test
    fun `setting change ignores the measured value alone`() {
        val solved = ExposureRules.applyMeasurement(base, 12.0)
        val sameWithNewEv = solved.copy(measuredEv100 = 12.04)
        assertFalse(ExposureRules.settingChanged(solved, sameWithNewEv))
    }

    @Test
    fun `free value follows the computed drum`() {
        assertEquals(base.shutter, base.freeValue)
        assertEquals(base.aperture, base.selectFree(Param.APERTURE).freeValue)
        assertEquals(base.iso, base.selectFree(Param.ISO).freeValue)
    }

    @Test
    fun `switching mode keeps the drum layout and the values`() {
        val state = base.withIso(400).selectFree(Param.APERTURE)
        val switched = state.withMode(MeterMode.AMBIENT)
        assertEquals(MeterMode.AMBIENT, switched.mode)
        assertEquals(Param.APERTURE, switched.freeParam)
        assertEquals(state.recency, switched.recency)
        assertEquals(state.iso, switched.iso)
        assertEquals(state.shutter, switched.shutter, 1e-12)
        assertEquals(state.aperture, switched.aperture, 1e-6f)
        assertEquals(null, switched.measuredEv100)
    }

    @Test
    fun `deviation is zero for a balanced state`() {
        val state = ExposureRules.applyMeasurement(base, 10.0).copy(measuredEv100 = 10.0)
        assertTrue(state.isBalanced)
    }

    @Test
    fun `locked contains the two fixed drums only`() {
        val state = base.selectFree(Param.ISO)
        assertEquals(setOf(Param.APERTURE, Param.SHUTTER), state.locked)
    }

    @Test
    fun `a balanced state survives a small meter drift`() {
        val state = ExposureRules.applyMeasurement(base, 12.0).copy(measuredEv100 = 12.0)
        val drifted = ExposureRules.applyMeasurement(state, 12.1).copy(measuredEv100 = 12.1)
        assertTrue(drifted.isBalanced)
    }
}
