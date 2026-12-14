package com.example.cw_thermalpowerstation.simulator.model

import java.time.Duration

data class DeviationLimits(val warning: Double = 2.0, val critical: Double = 4.0) {
    init {
        require(warning.isFinite() && critical.isFinite() && warning > 0.0 && critical > warning)
    }
}

data class ControlProfile(
    val signal: Signal,
    val mode: OperatingMode,
    val source: String,
    val version: Long,
    val expected: Double,
    val scale: Double,
    val direction: RiskDirection = signal.riskDirection,
    val limits: DeviationLimits = DeviationLimits(),
    val maxAge: Duration = Duration.ofSeconds(3),
    val dwell: Duration = Duration.ofSeconds(2),
    val hysteresis: Double = 0.5,
    val requiredAveragingPeriod: Duration? = null,
) {
    init {
        require(expected.isFinite() && scale.isFinite() && scale > 0.0)
        require(!maxAge.isNegative && !dwell.isNegative)
        require(hysteresis >= 0.0 && hysteresis < limits.warning)
        require(requiredAveragingPeriod == null || requiredAveragingPeriod > Duration.ZERO)
    }

    companion object {
        /** 32 and 40 mg/Nm³ on a complete demonstration daily average. */
        fun demonstrationDailyNox(version: Long = 1) = ControlProfile(
            Signal.NOX, OperatingMode.ON_LOAD, "Synthetic daily emissions profile", version,
            expected = 24.0, scale = 4.0, maxAge = Duration.ofDays(1),
            dwell = Duration.ZERO, requiredAveragingPeriod = Duration.ofDays(1),
        )
    }
}

data class DeviationAssessment(
    val quality: MeasurementQuality,
    val severity: Severity,
    val deviation: Double? = null,
    val smoothedResidual: Double? = null,
    val transitioned: Boolean = false,
)
