package com.example.cw_thermalpowerstation.simulator.model

import java.time.Instant

sealed interface SimulationEvent {
    data class Sample(val measurement: Measurement) : SimulationEvent
    data class UnitChanged(val unit: PowerUnit) : SimulationEvent
    data class AlarmChanged(val alarm: Alarm) : SimulationEvent
    data class Trip(val incidentId: String) : SimulationEvent
    data class TelemetryGap(val active: Boolean) : SimulationEvent
    data class CorrelatedDeviation(val supportingSignals: Set<Signal>) : SimulationEvent
    data object SessionInterrupted : SimulationEvent
    data object SessionCompleted : SimulationEvent
}

data class SimulationRecord(
    val sessionId: String,
    val sequence: Long,
    val at: Instant,
    val event: SimulationEvent,
)

data class SimulationSnapshot(
    val session: SimulationSession,
    val unit: PowerUnit,
    val now: Instant,
    val latest: Map<Signal, Measurement> = emptyMap(),
    val assessments: Map<Signal, DeviationAssessment> = emptyMap(),
    val activeAlarms: Map<Signal, Alarm> = emptyMap(),
    val faults: Set<Fault> = emptySet(),
    val lastSequence: Long = 0,
)
