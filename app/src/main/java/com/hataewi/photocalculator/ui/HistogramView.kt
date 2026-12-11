package com.hataewi.photocalculator.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import com.hataewi.photocalculator.ui.theme.Accent
import com.hataewi.photocalculator.ui.theme.Outline
import kotlin.math.ln

/**
 * Log-scaled luma histogram. 256 bins, drawn without any charting library.
 */
@Composable
fun HistogramView(
    bins: IntArray,
    modifier: Modifier = Modifier,
    barColor: Color = Accent,
    backgroundColor: Color = Color(0x66000000),
) {
    Canvas(modifier.background(backgroundColor)) {
        val grid = Stroke(width = 1f)
        for (i in 1..3) {
            val x = size.width * i / 4f
            drawLine(Outline.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height), grid.width)
        }
        if (bins.isEmpty()) return@Canvas
        val peak = bins.maxOrNull() ?: 0
        if (peak <= 0) return@Canvas
        val scale = size.height / ln(1f + peak)
        val barWidth = size.width / bins.size
        for (index in bins.indices) {
            val height = ln(1f + bins[index]) * scale
            if (height <= 0f) continue
            drawRect(
                color = barColor.copy(alpha = 0.9f),
                topLeft = Offset(index * barWidth, size.height - height),
                size = Size(barWidth + 0.6f, height),
            )
        }
    }
}

/** Small helper so previews and screenshots can show a stable histogram. */
@Composable
fun EmptyHistogram(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize().background(Color(0x66000000))) {
        drawLine(
            Outline.copy(alpha = 0.5f),
            Offset(0f, size.height),
            Offset(size.width, size.height),
            strokeWidth = 1f,
        )
    }
}
