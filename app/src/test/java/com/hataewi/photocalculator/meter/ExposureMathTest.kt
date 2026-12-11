package com.hataewi.photocalculator.meter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log2

class ExposureMathTest {

    @Test
    fun `sunny sixteen exposure value`() {
        // f/16, 1/125 s, ISO 100 is the classic EV 15 daylight reference.
        assertEquals(14.97, ExposureMath.ev100(16.0, 1.0 / 125.0, 100), 0.02)
    }

    @Test
    fun `indoor exposure value`() {
        assertEquals(9.94, ExposureMath.ev100(2.8, 1.0 / 125.0, 100), 0.02)
    }

    @Test
    fun `shutter round trip keeps the exposure value`() {
        for (ev in listOf(3.0, 8.0, 12.0, 15.5, 18.0)) {
            val shutter = ExposureMath.shutterFor(ev, 4.0, 400)
            assertEquals(ev, ExposureMath.ev100(4.0, shutter, 400), 1e-6)
        }
    }

    @Test
    fun `iso round trip`() {
        val iso = ExposureMath.isoFor(12.0, 2.8, 1.0 / 60.0)
        val shutter = ExposureMath.shutterFor(12.0, 2.8, iso)
        assertTrue(abs(ExposureMath.ev100(2.8, shutter, iso) - 12.0) < 0.05)
    }

    @Test
    fun `aperture round trip`() {
        val aperture = ExposureMath.apertureFor(12.0, 1.0 / 60.0, 400)
        assertEquals(12.0, ExposureMath.ev100(aperture, 1.0 / 60.0, 400), 1e-6)
    }

    @Test
    fun `lux and exposure value`() {
        assertEquals(0.0, ExposureMath.luxToEv(2.5), 1e-9)
        assertEquals(12.0, ExposureMath.luxToEv(10240.0), 1e-9)
        assertEquals(10240.0, ExposureMath.evToLux(12.0), 1e-6)
    }

    @Test
    fun `mid grey luma maps to the reference ev`() {
        // 18% linear reflectance is 118 in sRGB.
        assertEquals(12.0, ExposureMath.luminanceToEv(118.0), 0.15)
    }

    @Test
    fun `deviation is zero when settings match the scene`() {
        val ev = ExposureMath.ev100(2.8, 1.0 / 125.0, 100)
        assertEquals(0.0, ExposureMath.deviation(ev, 2.8, 1.0 / 125.0, 100), 1e-9)
    }

    @Test
    fun `one stop faster is one ev darker`() {
        val ev = ExposureMath.ev100(2.8, 1.0 / 125.0, 100)
        // 1/250 s instead of 1/125 s halves the light: one stop of underexposure.
        val deviation = ExposureMath.deviation(ev, 2.8, 1.0 / 250.0, 100)
        assertEquals(-1.0, deviation, 1e-9)
    }

    @Test
    fun `one stop slower is one ev brighter`() {
        val ev = ExposureMath.ev100(2.8, 1.0 / 125.0, 100)
        val deviation = ExposureMath.deviation(ev, 2.8, 1.0 / 60.0, 100)
        assertEquals(1.0, deviation, 0.06)
    }

    @Test
    fun `stops follow the third stop ladder`() {
        val shutters = Stops.shutters
        assertEquals(55, shutters.size)
        for (index in 1 until shutters.size) {
            val step = log2(shutters[index] / shutters[index - 1])
            // Real camera scales round to whole fractions, hence the wide tolerance.
            assertTrue("step $index was $step", step > 0.2 && step < 0.5)
        }
        assertTrue(shutters.first() < 1.0 / 8000.0 + 1e-9)
    }

    @Test
    fun `aperture scale is a third of a stop`() {
        val apertures = Stops.apertures
        assertEquals(37, apertures.size)
        assertEquals(1.0f, apertures.first(), 1e-6f)
        assertEquals(64f, apertures.last(), 0.01f)
        for (index in 1 until apertures.size) {
            val step = 2.0 * log2(apertures[index].toDouble() / apertures[index - 1])
            assertTrue("step $index was $step", step > 0.2 && step < 0.5)
        }
    }

    @Test
    fun `iso scale is a third of a stop`() {
        val isos = Stops.isos
        assertEquals(25, isos.first())
        assertEquals(51200, isos.last())
        for (index in 1 until isos.size) {
            val step = log2(isos[index].toDouble() / isos[index - 1])
            assertTrue("step $index was $step", step > 0.2 && step < 0.5)
        }
    }

    @Test
    fun `nearest stop snapping`() {
        assertEquals(2.8f, Stops.closestAperture(2.9), 1e-6f)
        assertEquals(1.0 / 400.0, Stops.closestShutter(1.0 / 390.0), 1e-9)
        assertEquals(400, Stops.closestIso(390))
    }
}
