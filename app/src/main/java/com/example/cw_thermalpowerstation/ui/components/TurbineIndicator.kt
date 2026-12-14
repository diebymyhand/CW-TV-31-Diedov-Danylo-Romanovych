package com.example.cw_thermalpowerstation.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cw_thermalpowerstation.data.model.title
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode

@Composable
internal fun TurbineIndicator(power: Double?, mode: OperatingMode?) {
    val load by animateFloatAsState(((power ?: 0.0) / 649.0).coerceIn(0.0, 1.0).toFloat(), label = "Навантаження")
    val colors = MaterialTheme.colorScheme
    val label = mode?.title ?: "Стан невідомий"
    Canvas(Modifier.fillMaxWidth().height(138.dp).semantics { contentDescription = "Ротор ГТ. $label" }) {
        val radius = size.minDimension * 0.33f
        drawLine(colors.outlineVariant, Offset(size.width * 0.08f, center.y), Offset(size.width * 0.92f, center.y),
            strokeWidth = 2.dp.toPx())
        drawCircle(colors.surface, radius * 1.15f, center)
        drawCircle(colors.outlineVariant, radius, center, style = Stroke(2.dp.toPx()))
        drawArc(colors.primary, -90f, 360f * load, false, center - Offset(radius, radius),
            androidx.compose.ui.geometry.Size(radius * 2, radius * 2), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
        repeat(6) { blade ->
            rotate(blade * 60f + load * 28f, center) {
                drawLine(colors.secondary, center + Offset(1f, -radius * .18f), center + Offset(radius * .25f, -radius * .72f),
                    strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        drawCircle(colors.primary, radius * .12f, center)
    }
}
