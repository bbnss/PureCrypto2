package com.bbnss.purecrypto2.ui.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bbnss.purecrypto2.domain.model.PricePoint

/**
 * Price line with a gradient fill. Touch and drag to inspect a point: [onScrub] receives the
 * point under the finger, then null when the finger lifts.
 */
@Composable
fun PriceChart(
    points: List<PricePoint>,
    lineColor: Color,
    guideColor: Color,
    description: String,
    onScrub: (PricePoint?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by remember(points) { mutableStateOf<Int?>(null) }
    val haptics = LocalHapticFeedback.current
    if (points.size < 2) return

    val t0 = points.first().time
    val span = (points.last().time - t0).coerceAtLeast(1)
    val min = points.minOf { it.price }
    val max = points.maxOf { it.price }
    val range = (max - min).takeIf { it > 0 } ?: (max.takeIf { it > 0 } ?: 1.0)

    Canvas(
        modifier
            .semantics { contentDescription = description }
            .pointerInput(points) {
                fun indexAt(x: Float): Int {
                    val t = t0 + (x / size.width).coerceIn(0f, 1f) * span
                    // Nearest point in time (points are sorted).
                    var i = points.binarySearch { it.time.compareTo(t.toLong()) }
                    if (i < 0) {
                        val ins = -i - 1
                        i = when {
                            ins <= 0 -> 0
                            ins >= points.size -> points.lastIndex
                            t - points[ins - 1].time < points[ins].time - t -> ins - 1
                            else -> ins
                        }
                    }
                    return i
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun update(x: Float) {
                        val i = indexAt(x)
                        if (i != selected) {
                            if (selected == null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selected = i
                            onScrub(points[i])
                        }
                    }
                    update(down.position.x)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        update(change.position.x)
                        change.consume()
                    }
                    selected = null
                    onScrub(null)
                }
            },
    ) {
        val top = 8.dp.toPx()
        val bottom = size.height - 8.dp.toPx()
        val h = bottom - top
        fun x(p: PricePoint) = ((p.time - t0).toFloat() / span) * size.width
        fun y(p: PricePoint) = (top + h * (1 - (p.price - min) / range)).toFloat()

        val line = Path()
        points.forEachIndexed { i, p -> if (i == 0) line.moveTo(x(p), y(p)) else line.lineTo(x(p), y(p)) }
        val fill = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), lineColor.copy(alpha = 0f)), startY = top, endY = size.height))
        // Dashed guide at the opening price, to see at a glance if the range closed up or down.
        val openY = y(points.first())
        drawLine(guideColor, Offset(0f, openY), Offset(size.width, openY), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        drawPath(line, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        selected?.let { i ->
            val p = points[i]
            val px = x(p)
            drawLine(guideColor, Offset(px, 0f), Offset(px, size.height), strokeWidth = 1.dp.toPx())
            drawCircle(lineColor, radius = 5.dp.toPx(), center = Offset(px, y(p)))
            drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(px, y(p)))
        }
    }
}
