package com.hataewi.photocalculator.capture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Simulates how a frozen frame would look at another exposure.
 *
 * A phone camera cannot physically deliver a 30 s exposure with f/1.8 in
 * daylight, so instead of re-exposing we apply the equivalent digital gain. The
 * perceptual gamma keeps the result visually close to a real exposure change.
 */
object FrameSimulator {

    /** Perceptual gamma used when mapping stops to 8-bit gain. */
    private const val GAMMA = 0.45

    fun gainFor(deltaEv: Double): Double =
        2.0.pow(deltaEv * GAMMA).coerceIn(0.02, 50.0)

    fun apply(source: Bitmap, deltaEv: Double): Bitmap {
        val gain = gainFor(deltaEv).toFloat()
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val matrix = ColorMatrix().apply { setScale(gain, gain, gain, 1f) }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }

    /** 256-bin luma histogram of a rendered frame. */
    fun histogram(bitmap: Bitmap, step: Int = 2): IntArray {
        val bins = IntArray(256)
        val width = bitmap.width
        val height = bitmap.height
        if (width == 0 || height == 0) return bins
        val pixels = IntArray(width)
        var y = 0
        while (y < height) {
            bitmap.getPixels(pixels, 0, width, 0, y, width, 1)
            var x = 0
            while (x < width) {
                val pixel = pixels[x]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val luma = (0.2126 * r + 0.7152 * g + 0.0722 * b).roundToInt().coerceIn(0, 255)
                bins[luma]++
                x += step
            }
            y += step
        }
        return bins
    }
}
