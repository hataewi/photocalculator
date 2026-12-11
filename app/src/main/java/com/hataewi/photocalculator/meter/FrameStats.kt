package com.hataewi.photocalculator.meter

import java.nio.ByteBuffer

/** Luminance histogram plus mean Y/U/V of one camera frame. */
class FrameStats(
    val histogram: IntArray,
    val meanY: Double,
    val meanU: Double,
    val meanV: Double,
) {
    val peak: Int get() = histogram.maxOrNull() ?: 0

    companion object {
        val EMPTY = FrameStats(IntArray(256), 0.0, 128.0, 128.0)

        /**
         * Samples a YUV_420_888 frame. Plane buffers from a [android.media.Image]
         * are slices, so the row/pixel strides have to be honoured explicitly.
         */
        fun fromYuv420(
            width: Int,
            height: Int,
            y: ByteBuffer,
            yRowStride: Int,
            yPixelStride: Int,
            u: ByteBuffer,
            uRowStride: Int,
            uPixelStride: Int,
            v: ByteBuffer,
            vRowStride: Int,
            vPixelStride: Int,
            sampleStep: Int = 4,
        ): FrameStats {
            if (width <= 0 || height <= 0) return EMPTY
            val step = sampleStep.coerceAtLeast(1)
            val histogram = IntArray(256)
            var sumY = 0L
            var sumU = 0L
            var sumV = 0L
            var samples = 0

            var row = 0
            while (row < height) {
                var col = 0
                while (col < width) {
                    val yIndex = row * yRowStride + col * yPixelStride
                    if (yIndex in 0 until y.limit()) {
                        val luma = y.get(yIndex).toInt() and 0xFF
                        histogram[luma]++
                        sumY += luma
                    }

                    val uvRow = row / 2
                    val uvCol = col / 2
                    val uIndex = uvRow * uRowStride + uvCol * uPixelStride
                    if (uIndex in 0 until u.limit()) sumU += (u.get(uIndex).toInt() and 0xFF)
                    val vIndex = uvRow * vRowStride + uvCol * vPixelStride
                    if (vIndex in 0 until v.limit()) sumV += (v.get(vIndex).toInt() and 0xFF)

                    samples++
                    col += step
                }
                row += step
            }

            if (samples == 0) return EMPTY
            return FrameStats(
                histogram = histogram,
                meanY = sumY.toDouble() / samples,
                meanU = sumU.toDouble() / samples,
                meanV = sumV.toDouble() / samples,
            )
        }
    }
}
