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
    fun `turning the free shutter fixes it and frees the previous drum`() {
        val turned = base.withShutter(1.0 / 250.0)
        assertEquals(Param.ISO, turned.freeParam)
        assertEquals(Param.SHUTTER, turned.lastRotated)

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
        assertEquals(Param.APERTURE, turned.lastRotated)

        val solved = ExposureRules.applyMeasurement(turned, 12.0).copy(measuredEv100 = 12.0)
        assertEquals(8f, solved.aperture, 1e-6f)
        assertTrue(abs(solved.deviationEv!!) < 0.2)
    }

    @Test
    fun `selecting a drum hands it the free slot`() {
        val state = base.selectFree(Param.ISO)
        assertEquals(Param.ISO, state.freeParam)
        assertEquals(Param.SHUTTER, state.lastRotated)

        val solved = ExposureRules.applyMeasurement(state, 12.0).copy(measuredEv100 = 12.0)
        assertEquals(1.0 / 125.0, solved.shutter, 1e-9)
        assertEquals(2.8f, solved.aperture, 1e-6f)
        assertTrue(abs(solved.deviationEv!!) < 0.2)
    }

    @Test
    fun `the free slot follows the rotation order`() {
        val first = base.withShutter(1.0 / 60.0)
        assertEquals(Param.ISO, first.freeParam)

        val second = first.withIso(400)
        assertEquals(Param.SHUTTER, second.freeParam)
        assertEquals(Param.ISO, second.lastRotated)

        val third = second.withShutter(1.0 / 250.0)
        assertEquals(Param.ISO, third.freeParam)
        assertEquals(Param.SHUTTER, third.lastRotated)
    }

    @Test
    fun `impossible exposure is flagged`() {
        val state = ExposureRules.applyMeasurement(base, 20.0)
        assertTrue(state.outOfRange)
        assertEquals(Stops.minShutter, state.shutter, 1e-12)
    }

    @Test
    fun `switching mode returns to the automatic shutter`() {
        val state = base.withIso(400).selectFree(Param.APERTURE)
        val switched = state.withMode(MeterMode.CAMERA)
        assertEquals(Param.SHUTTER, switched.freeParam)
        assertEquals(Param.ISO, switched.lastRotated)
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
