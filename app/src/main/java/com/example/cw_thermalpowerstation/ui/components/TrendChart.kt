package com.example.cw_thermalpowerstation.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity
import com.example.cw_thermalpowerstation.data.model.displayUnit
import com.example.cw_thermalpowerstation.data.model.formatted
import com.example.cw_thermalpowerstation.data.model.localText
import com.example.cw_thermalpowerstation.data.model.title
import com.example.cw_thermalpowerstation.data.remote.dto.LoadPoint
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.RiskDirection
import com.example.cw_thermalpowerstation.simulator.model.Signal
import java.time.Duration
import java.time.Instant

private val interval = Duration.ofSeconds(1)

internal data class TimeWindow(val from: Instant, val to: Instant) {
    fun fraction(at: Instant): Float = (Duration.between(from, at).toMillis().toDouble() /
        Duration.between(from, to).toMillis().coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)
}

private data class Point(val time: Instant, val value: Double)
private data class Band(val time: Instant, val expected: Double, val scale: Double)

internal fun findGaps(points: List<TelemetryEntity>, window: TimeWindow): List<Pair<Instant, Instant>> {
    val times = points.map { it.measuredAtUtc }.filter { it >= window.from && it <= window.to }.distinct()
    if (times.isEmpty()) return listOf(window.from to window.to)
    return (listOf(window.from) + times + window.to).zipWithNext().mapNotNull { (first, next) ->
        first.plus(interval).takeIf { it < next }?.let { it to next }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrendChart(
    signal: Signal,
    rows: List<TelemetryEntity>,
    loadPlan: List<LoadPoint>,
    window: TimeWindow,
    gaps: List<Pair<Instant, Instant>>,
) {
    val colors = MaterialTheme.colorScheme
    val visible = remember(rows, window) { rows.filter { it.measuredAtUtc >= window.from && it.measuredAtUtc <= window.to } }
    val facts = remember(visible) {
        visible.map { row ->
            row.value?.takeIf { row.quality == MeasurementQuality.GOOD.name && it.isFinite() }
                ?.let { Point(row.measuredAtUtc, it) }
        }
    }
    val bands = remember(visible) {
        visible.map { row ->
            val expected = row.controlExpected
            val scale = row.controlScale
            if (expected != null && scale != null) Band(row.measuredAtUtc, expected, scale) else null
        }
    }
    val plan = remember(loadPlan, window) {
        val dated = loadPlan.mapNotNull {
            val at = runCatching { Instant.parse(it.atUtc) }.getOrNull()
            at?.let { time -> Point(time, it.targetMw) }
        }.sortedBy { it.time }
        listOfNotNull(dated.lastOrNull { it.time < window.from }?.copy(time = window.from)) +
            dated.filter { it.time >= window.from && it.time <= window.to }
    }
    val directions = when (signal.riskDirection) {
        RiskDirection.BOTH -> listOf(-1, 1)
        RiskDirection.HIGH -> listOf(1)
        RiskDirection.LOW -> listOf(-1)
    }
    val bounds = facts.filterNotNull().map { it.value } + plan.map { it.value } +
        bands.filterNotNull().flatMap { band -> directions.map { band.expected + it * 4 * band.scale } }
    val low = bounds.minOrNull() ?: 0.0
    val high = maxOf(bounds.maxOrNull() ?: 1.0, low + 1.0)
    val haveBands = bands.any { it != null }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Legend("Факт", colors.primary)
        if (signal == Signal.NET_POWER) Legend("План", colors.tertiary)
        if (haveBands) {
            Legend("N / W · D = 2", colors.secondary)
            Legend("W / C · D = 4", colors.error)
        }
        if (gaps.isNotEmpty()) Legend("Прогалина", colors.outline)
    }
    if (!haveBands) Text("Межу не задано", style = MaterialTheme.typography.bodySmall)
    if (facts.all { it == null }) {
        val label = if (visible.any { it.quality == MeasurementQuality.NOT_APPLICABLE.name }) "Не застосовується" else "Валідних вимірів немає"
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
    Text(signal.displayUnit, style = MaterialTheme.typography.labelMedium)
    Row(Modifier.fillMaxWidth().height(158.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.fillMaxHeight().width(58.dp), verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End) {
            listOf(high, (high + low) / 2.0, low).forEach { Text(it.formatted(1), style = MaterialTheme.typography.labelSmall) }
        }
        val description = "${signal.title}. Фактичні значення, режимні межі та прогалини."
        Canvas(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = description }) {
            val pad = 7.dp.toPx()
            val h = size.height - 2 * pad
            fun x(time: Instant) = window.fraction(time) * size.width
            fun y(value: Double) = pad + h * (1 - ((value - low) / (high - low)).toFloat())
            fun offset(point: Point) = Offset(x(point.time), y(point.value))
            val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
            fun connect(points: List<Point?>, color: Color, dashed: Boolean = false) {
                points.zipWithNext().forEach { (left, right) ->
                    if (left != null && right != null && Duration.between(left.time, right.time) <= interval) {
                        drawLine(color, offset(left), offset(right), if (dashed) 1.1.dp.toPx() else 2.dp.toPx(),
                            pathEffect = if (dashed) dash else null)
                    }
                }
            }
            gaps.forEach { (from, to) ->
                drawRect(colors.outline.copy(alpha = .20f), Offset(x(from), pad), Size(x(to) - x(from), h))
            }
            listOf(high, (high + low) / 2.0, low).forEach { value ->
                drawLine(colors.outlineVariant, Offset(0f, y(value)), Offset(size.width, y(value)))
            }
            directions.forEach { direction ->
                connect(bands.map { it?.let { band -> Point(band.time, band.expected + direction * 2 * band.scale) } },
                    colors.secondary, dashed = true)
                connect(bands.map { it?.let { band -> Point(band.time, band.expected + direction * 4 * band.scale) } },
                    colors.error, dashed = true)
            }
            plan.forEachIndexed { index, current ->
                val next = plan.getOrNull(index + 1)
                val right = Offset(x(next?.time ?: window.to), y(current.value))
                drawLine(colors.tertiary, offset(current), right, 2.dp.toPx())
                if (next != null) drawLine(colors.tertiary, right, offset(next), 2.dp.toPx())
            }
            connect(facts, colors.primary)
            facts.filterNotNull().takeIf { it.size < 25 }?.forEach { drawCircle(colors.primary, 2.dp.toPx(), offset(it)) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 64.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(window.from.localText().substringAfter(' ').substringBeforeLast(' '), style = MaterialTheme.typography.labelSmall)
        Text(window.to.localText().substringAfter(' ').substringBeforeLast(' '), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(width = 12.dp, height = 3.dp).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
