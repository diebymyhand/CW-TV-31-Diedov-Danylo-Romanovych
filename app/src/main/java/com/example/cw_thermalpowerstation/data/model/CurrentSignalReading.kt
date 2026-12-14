package com.example.cw_thermalpowerstation.data.model

import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality

data class SignalReading(
    val lastValidMeasurement: TelemetryEntity?,
    val quality: MeasurementQuality,
    val latestMeasurement: TelemetryEntity?,
    val isStale: Boolean,
)
