package com.example.cw_thermalpowerstation.ui.components

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.example.cw_thermalpowerstation.data.model.SignalReading
import com.example.cw_thermalpowerstation.data.model.displayUnit
import com.example.cw_thermalpowerstation.data.model.formatted
import com.example.cw_thermalpowerstation.data.model.localText
import com.example.cw_thermalpowerstation.data.model.title
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.Severity
import com.example.cw_thermalpowerstation.simulator.model.Signal

@Composable
internal fun SignalMetric(signal: Signal, reading: SignalReading?, severity: Severity?, mode: OperatingMode?) {
    val latest = reading?.latestMeasurement
    val valid = reading?.lastValidMeasurement
    val notApplicable = latest?.quality == MeasurementQuality.NOT_APPLICABLE.name ||
        signal == Signal.NET_LHV_EFFICIENCY && mode == OperatingMode.STARTING
    val value = valid?.value.takeUnless { notApplicable }
    val showBands = latest?.controlScale != null && mode == OperatingMode.ON_LOAD
    val severityText = if (!showBands) "Межу не задано" else "Рівень ${severity?.name ?: "—"}"
    val qualifier = latest?.let { MeasurementQuality.valueOf(it.quality).title } ?: "Дані відсутні"
    val freshness = "Дані застаріли".takeIf { reading?.isStale == true && !notApplicable }
    val digits = if (signal in setOf(Signal.GAS_PRESSURE, Signal.STEAM_PRESSURE)) 2 else 1
    Metric(signal.title, if (notApplicable) "Не застосовується" else value?.formatted(digits) ?: "—",
        if (notApplicable) "" else signal.displayUnit)
    Text(listOfNotNull(qualifier.takeUnless { notApplicable }, freshness, severityText, valid?.measuredAtUtc?.localText())
        .joinToString(" · "), style = MaterialTheme.typography.bodySmall,
        color = if (severity == Severity.C) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
