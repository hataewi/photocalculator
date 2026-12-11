package com.hataewi.photocalculator.meter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ExposureRulesTest {

    private val base = ExposureState(aperture = 2.8f, shutter = 1.0 / 125.0, iso = 100)

    @Test
    fun `auto mode picks a shutter that matches the scene`() {
        val state = ExposureRules.applyMeasurement(base, 12.0)
        val deviation = ExposureMath.deviation(12.0, state.aperture.toDouble(), state.shutter, state.iso)
        assertTrue(abs(deviation) < 0.2)
        assertEquals(100, state.iso)
        assertFalse(state.outOfRange)
    }

    @Test
    fun `auto mode raises iso when the shutter runs out`() {
        val state = ExposureRules.applyMeasurement(base.copy(aperture = 16f), 0.5)
            .copy(measuredEv100 = 0.5)
        assertTrue(state.iso > 100)
        assertTrue(abs(state.deviationEv!!) < 0.5)
    }

    @Test
    fun `locking aperture and iso solves the shutter`() {
        val locked = base.copy(locked = setOf(Param.APERTURE, Param.ISO))
        val state = ExposureRules.applyMeasurement(locked, 12.0)
        val expected = ExposureMath.shutterFor(12.0, state.aperture.toDouble(), state.iso)
        assertEquals(expected, state.shutter, expected * 0.06)
        assertEquals(base.iso, state.iso)
    }

    @Test
    fun `locking shutter and iso solves the aperture`() {
        val locked = base.copy(locked = setOf(Param.SHUTTER, Param.ISO), aperture = 8f)
        val state = ExposureRules.applyMeasurement(locked, 12.0)
        val expected = ExposureMath.apertureFor(12.0, state.shutter, state.iso)
        assertTrue(abs(state.aperture - expected) < expected * 0.12)
    }

    @Test
    fun `locking aperture and shutter solves the iso`() {
        val locked = base.copy(locked = setOf(Param.APERTURE, Param.SHUTTER))
        val state = ExposureRules.applyMeasurement(locked, 12.0)
        val expected = ExposureMath.isoFor(12.0, state.aperture.toDouble(), state.shutter)
        assertTrue(abs(state.iso - expected) <= expected * 0.15 + 25)
    }

    @Test
    fun `three locks keep the chosen values`() {
        val locked = base.copy(locked = setOf(Param.APERTURE, Param.SHUTTER, Param.ISO))
        val state = ExposureRules.applyMeasurement(locked, 12.0)
        assertEquals(base.aperture, state.aperture, 1e-6f)
        assertEquals(base.shutter, state.shutter, 1e-12)
        assertEquals(base.iso.toFloat(), state.iso.toFloat(), 1e-6f)
    }

    @Test
    fun `impossible exposure is flagged`() {
        val state = ExposureRules.applyMeasurement(base, 20.0)
        assertTrue(state.outOfRange)
        assertEquals(Stops.minShutter, state.shutter, 1e-12)
    }

    @Test
    fun `stepping a parameter pins it`() {
        val state = ExposureRules.step(base, Param.ISO, up = true)
        assertTrue(Param.ISO in state.locked)
        assertEquals(125, state.iso)
    }

    @Test
    fun `toggling a lock twice restores the free state`() {
        val locked = ExposureRules.toggleLock(base, Param.ISO)
        val unlocked = ExposureRules.toggleLock(locked, Param.ISO)
        assertTrue(unlocked.locked.isEmpty())
    }

    @Test
    fun `deviation is zero for a balanced state`() {
        val state = ExposureRules.applyMeasurement(base, 10.0).copy(measuredEv100 = 10.0)
        assertTrue(state.isBalanced)
    }

    @Test
    fun `a pinned shutter keeps its value and solves iso`() {
        val pinned = base.copy(
            aperture = 1.4f,
            shutter = 1.0 / 400.0,
            iso = 100,
            locked = setOf(Param.SHUTTER),
        )
        val state = ExposureRules.applyMeasurement(pinned, 9.6)
        assertEquals(1.0 / 400.0, state.shutter, 1e-9)
        assertTrue("iso was ${state.iso}", state.iso in 80..125)
    }

    @Test
    fun `stepping the shutter survives the next meter update`() {
        // up = more exposure = a longer shutter time.
        val stepped = ExposureRules.step(base.copy(aperture = 1.4f), Param.SHUTTER, up = true)
        assertTrue(stepped.shutter > base.shutter)
        val after = ExposureRules.applyMeasurement(stepped, 9.6)
        assertEquals(stepped.shutter, after.shutter, 1e-9)
    }
}
