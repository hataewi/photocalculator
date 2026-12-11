package com.hataewi.photocalculator.meter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class FrameStatsTest {

    @Test
    fun `histogram counts every sampled luma`() {
        val width = 4
        val height = 4
        val y = ByteBuffer.wrap(ByteArray(width * height) { 100.toByte() })
        val u = ByteBuffer.wrap(ByteArray(4) { 128.toByte() })
        val v = ByteBuffer.wrap(ByteArray(4) { 128.toByte() })

        val stats = FrameStats.fromYuv420(
            width, height,
            y, width, 1,
            u, 2, 1,
            v, 2, 1,
            sampleStep = 1,
        )

        assertEquals(16, stats.histogram.sum())
        assertEquals(16, stats.histogram[100])
        assertEquals(100.0, stats.meanY, 1e-6)
        assertEquals(128.0, stats.meanU, 1e-6)
    }

    @Test
    fun `row stride is honoured`() {
        val width = 2
        val height = 2
        val rowStride = 8
        val plane = ByteArray(rowStride * height)
        // Only the first two columns of every row carry real luma.
        for (row in 0 until height) {
            plane[row * rowStride] = 50.toByte()
            plane[row * rowStride + 1] = 200.toByte()
        }
        val y = ByteBuffer.wrap(plane)
        val u = ByteBuffer.wrap(ByteArray(4) { 128.toByte() })
        val v = ByteBuffer.wrap(ByteArray(4) { 128.toByte() })

        val stats = FrameStats.fromYuv420(
            width, height,
            y, rowStride, 1,
            u, 2, 1,
            v, 2, 1,
            sampleStep = 1,
        )

        assertEquals(2, stats.histogram[50])
        assertEquals(2, stats.histogram[200])
        assertEquals(125.0, stats.meanY, 1e-6)
    }
}

class ColorTempTest {

    @Test
    fun `neutral grey sits at daylight`() {
        val cct = ColorTemp.fromYuv(200.0, 128.0, 128.0)
        assertTrue("cct was $cct", cct != null && cct in 6000..7000)
    }

    @Test
    fun `warm cast reads lower than daylight`() {
        val neutral = ColorTemp.fromYuv(200.0, 128.0, 128.0)!!
        val warm = ColorTemp.fromYuv(200.0, 110.0, 160.0)!!
        assertTrue("warm $warm must be below neutral $neutral", warm < neutral)
    }

    @Test
    fun `dark frames have no colour temperature`() {
        assertNull(ColorTemp.fromYuv(2.0, 128.0, 128.0))
    }

    @Test
    fun `mccamy reference points`() {
        val d65 = ColorTemp.fromChromaticity(0.3127, 0.3290)!!
        assertTrue("d65 was $d65", d65 in 6300..6800)
    }
}
