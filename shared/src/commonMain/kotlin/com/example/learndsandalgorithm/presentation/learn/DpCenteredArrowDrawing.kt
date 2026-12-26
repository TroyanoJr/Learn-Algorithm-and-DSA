package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** Draw after the cell backgrounds so the arrow tips enter the top center of the cards. */
internal fun DrawScope.drawCenteredDpArrow(startX: Float, endX: Float, laneY: Float, sourceY: Float,
    destinationY: Float, fraction: Float, sourceColor: Color, destinationColor: Color) {
    val segments = dpArrowSegments(startX, endX, laneY, sourceY, destinationY, fraction)
    fun DpArrowPoint.offset() = Offset(x.dp.toPx(), y.dp.toPx())
    segments.forEach { s ->
        drawLine(if (s.index == 0) sourceColor else destinationColor, s.from.offset(), s.to.offset(), 1.dp.toPx())
    }
    val last = segments.lastOrNull() ?: return
    val tip = last.to.offset(); val delta = tip - last.from.offset()
    val length = sqrt(delta.x * delta.x + delta.y * delta.y)
    if (length <= 0f) return
    val direction = delta / length
    val h = minOf(3.dp.toPx(), length)
    val base = tip - direction * h
    val normal = Offset(-direction.y, direction.x) * h
    val color = if (last.index == 0) sourceColor else destinationColor
    drawLine(color, tip, base + normal, 1.dp.toPx())
    drawLine(color, tip, base - normal, 1.dp.toPx())
}
