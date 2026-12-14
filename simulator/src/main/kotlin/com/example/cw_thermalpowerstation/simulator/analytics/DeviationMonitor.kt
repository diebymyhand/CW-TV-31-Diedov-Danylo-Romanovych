package com.example.cw_thermalpowerstation.simulator.analytics

import com.example.cw_thermalpowerstation.simulator.model.ControlProfile
import com.example.cw_thermalpowerstation.simulator.model.DeviationAssessment
import com.example.cw_thermalpowerstation.simulator.model.Measurement
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.Severity
import java.time.Duration
import java.time.Instant

/** Keeps one signal's decision state. Pass null to recheck the last sample's age. */
class DeviationMonitor {
    private var last: Measurement? = null
    private var severity = Severity.N
    private var pending: Pair<Severity, Instant>? = null
    private var smoothed: Double? = null
    private var profileKey: Pair<OperatingMode, Long>? = null

    fun assess(measurement: Measurement?, profile: ControlProfile?, now: Instant): DeviationAssessment {
        if (profile != null) {
            require(measurement == null || measurement.signal == profile.signal)
        }
        val previous = last
        val isNew = measurement != null && (previous == null ||
            measurement.sequence > previous.sequence && measurement.measuredAt >= previous.measuredAt)
        if (isNew) last = measurement

        val key = profile?.let { it.mode to it.version }
        if (key != profileKey) {
            pending = null
            smoothed = null
            profileKey = key
        }

        val current = last
        val quality = current?.qualityAt(now, profile?.maxAge ?: Duration.ofSeconds(3))
            ?: MeasurementQuality.MISSING
        if (quality != MeasurementQuality.GOOD) return unavailable(quality)
        if (profile == null || current == null) return unavailable(MeasurementQuality.GOOD)
        val emission = current.emission
        if (profile.requiredAveragingPeriod != null &&
            (emission == null || emission.averagingPeriod != profile.requiredAveragingPeriod ||
                emission.completeness != 1.0)
        ) return unavailable(MeasurementQuality.INVALID)

        val residual = (checkNotNull(current.value) - profile.expected) / profile.scale
        if (!residual.isFinite()) return unavailable(MeasurementQuality.INVALID)
        val deviation = profile.direction.deviation(residual)
        if (measurement == null) pending = null
        if (!isNew) return DeviationAssessment(quality, severity, deviation, smoothed)

        if (previous != null && Duration.between(previous.measuredAt, current.measuredAt) > profile.maxAge) {
            pending = null
        }
        smoothed = smoothed?.let { it * 0.8 + residual * 0.2 } ?: residual
        val target = when {
            deviation > profile.limits.critical -> Severity.C
            severity == Severity.C && deviation > profile.limits.critical - profile.hysteresis -> Severity.C
            deviation > profile.limits.warning -> Severity.W
            severity != Severity.N && deviation > profile.limits.warning - profile.hysteresis -> Severity.W
            else -> Severity.N
        }
        if (target == severity) {
            pending = null
            return DeviationAssessment(quality, severity, deviation, smoothed)
        }

        val since = pending?.takeIf { it.first == target }?.second ?: current.measuredAt
        pending = target to since
        if (Duration.between(since, current.measuredAt) < profile.dwell) {
            return DeviationAssessment(quality, severity, deviation, smoothed)
        }

        severity = target
        pending = null
        return DeviationAssessment(quality, severity, deviation, smoothed, transitioned = true)
    }

    private fun unavailable(quality: MeasurementQuality): DeviationAssessment {
        pending = null
        return DeviationAssessment(quality, severity)
    }
}
