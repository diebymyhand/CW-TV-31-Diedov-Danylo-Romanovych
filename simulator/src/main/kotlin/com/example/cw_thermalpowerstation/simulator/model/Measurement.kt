package com.example.cw_thermalpowerstation.simulator.model

import java.time.Duration
import java.time.Instant

enum class MeasurementQuality { GOOD, SUSPECT, INVALID, MISSING, STALE, NOT_APPLICABLE }
enum class MeasurementOrigin { SIMULATED, CALCULATED, EXTERNAL }

data class ReferenceBasis(
    val description: String,
    val dryGas: Boolean? = null,
    val referenceOxygenPercent: Double? = null,
)

data class EmissionSample(
    val measuredConcentration: Double,
    val correctedConcentration: Double,
    val oxygenPercent: Double,
    val averagingPeriod: Duration,
    val completeness: Double,
)

data class Measurement(
    val sessionId: String,
    val unitId: String,
    val signal: Signal,
    val value: Double?,
    val physicalUnit: PhysicalUnit,
    val basis: ReferenceBasis,
    val measuredAt: Instant,
    val receivedAt: Instant,
    val quality: MeasurementQuality,
    val origin: MeasurementOrigin,
    val sequence: Long,
    val emission: EmissionSample? = null,
    val controlProfile: ControlProfile? = null,
) {
    fun qualityAt(now: Instant, maxAge: Duration): MeasurementQuality = when {
        quality != MeasurementQuality.GOOD -> quality
        value == null -> MeasurementQuality.MISSING
        !value.isFinite() || receivedAt < measuredAt || receivedAt > now ||
            physicalUnit != signal.unit || basis != signal.basis -> MeasurementQuality.INVALID
        Duration.between(measuredAt, now) > maxAge -> MeasurementQuality.STALE
        else -> MeasurementQuality.GOOD
    }
}
