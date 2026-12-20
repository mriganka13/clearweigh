package io.github.mriganka13.clearweigh.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mriganka13.clearweigh.domain.BodyMetricsCalculator
import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import io.github.mriganka13.clearweigh.model.WeightUnit
import kotlin.math.abs

@Composable
fun WeightTrendChart(
    measurements: List<ScaleMeasurement>,
    unit: WeightUnit,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 180.dp,
    showDetails: Boolean = true,
) {
    // Chronological order (oldest -> newest)
    val points = remember(measurements) {
        measurements.sortedBy { it.timestampEpochMillis }
    }
    if (points.isEmpty()) return

    var selectedIndex by remember(points.size) { mutableIntStateOf(points.lastIndex) }
    val safeSelected = selectedIndex.coerceIn(0, points.lastIndex)
    val selected = points[safeSelected]

    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val surfaceColor = MaterialTheme.colorScheme.surface

    val minKg = remember(points) { points.minOf { it.weightKg } }
    val maxKg = remember(points) { points.maxOf { it.weightKg } }
    val spanKg = (maxKg - minKg).coerceAtLeast(0.8)
    val padKg = spanKg * 0.18
    val lowKg = (minKg - padKg).coerceAtLeast(0.0)
    val highKg = maxKg + padKg
    val deltaKg = points.last().weightKg - points.first().weightKg

    Column(modifier = modifier.fillMaxWidth()) {
        if (showDetails) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = BodyMetricsCalculator.formatWeight(selected.weightKg, unit),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = formatTimestamp(selected.timestampEpochMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column {
                    Text(
                        text = BodyMetricsCalculator.formatDelta(deltaKg, unit),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (deltaKg <= 0.02) Color(0xFF158057) else MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Period change",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .pointerInput(points) {
                    detectTapGestures { tapOffset ->
                        if (points.size == 1) {
                            selectedIndex = 0
                            return@detectTapGestures
                        }
                        val width = size.width.toFloat()
                        val nearest = points.indices.minByOrNull { idx ->
                            val x = 16f + (width - 32f) * (idx.toFloat() / (points.size - 1))
                            abs(x - tapOffset.x)
                        }
                        if (nearest != null) selectedIndex = nearest
                    }
                },
        ) {
            val leftPad = 14.dp.toPx()
            val rightPad = 14.dp.toPx()
            val topPad = 12.dp.toPx()
            val bottomPad = 12.dp.toPx()
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            // Horizontal dashed guide lines
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            for (step in 0..2) {
                val y = topPad + plotH * (step / 2f)
                drawLine(
                    color = gridColor.copy(alpha = 0.65f),
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + plotW, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dash,
                )
            }

            fun pointOffset(index: Int): Offset {
                val x = if (points.size == 1) {
                    leftPad + plotW / 2f
                } else {
                    leftPad + plotW * (index.toFloat() / (points.size - 1))
                }
                val norm = ((points[index].weightKg - lowKg) / (highKg - lowKg)).toFloat().coerceIn(0f, 1f)
                val y = topPad + plotH * (1f - norm)
                return Offset(x, y)
            }

            val offsets = points.indices.map { pointOffset(it) }

            if (offsets.size >= 2) {
                val linePath = Path().apply {
                    moveTo(offsets.first().x, offsets.first().y)
                    for (i in 1 until offsets.size) {
                        val prev = offsets[i - 1]
                        val curr = offsets[i]
                        val midX = (prev.x + curr.x) / 2f
                        cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(offsets.last().x, topPad + plotH)
                    lineTo(offsets.first().x, topPad + plotH)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(primary.copy(alpha = 0.25f), Color.Transparent),
                        startY = topPad,
                        endY = topPad + plotH,
                    ),
                )
                drawPath(
                    path = linePath,
                    color = primary,
                    style = Stroke(
                        width = 2.6.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }

            // Data dots
            offsets.forEachIndexed { idx, pt ->
                val isSel = showDetails && idx == safeSelected
                if (isSel) {
                    drawLine(
                        color = primary.copy(alpha = 0.35f),
                        start = Offset(pt.x, topPad),
                        end = Offset(pt.x, topPad + plotH),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                    drawCircle(color = primary.copy(alpha = 0.2f), radius = 10.dp.toPx(), center = pt)
                }
                if (points.size <= 35 || isSel) {
                    drawCircle(color = surfaceColor, radius = if (isSel) 5.dp.toPx() else 3.5.dp.toPx(), center = pt)
                    drawCircle(color = primary, radius = if (isSel) 3.5.dp.toPx() else 2.2.dp.toPx(), center = pt)
                }
            }
        }

        if (showDetails) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Low: ${BodyMetricsCalculator.formatWeight(minKg, unit)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "High: ${BodyMetricsCalculator.formatWeight(maxKg, unit)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
