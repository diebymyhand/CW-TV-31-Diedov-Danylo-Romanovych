package com.example.cw_thermalpowerstation.data.model

import com.example.cw_thermalpowerstation.data.local.entity.SimulationEventEntity
import com.example.cw_thermalpowerstation.simulator.model.SimulationEvent
import com.example.cw_thermalpowerstation.simulator.model.SimulationRecord

internal fun SimulationRecord.toEntity(): SimulationEventEntity {
    val (kind, details, incidentId) = when (val event = event) {
        is SimulationEvent.UnitChanged -> Triple("UNIT_CHANGED", event.unit.mode.name, null)
        is SimulationEvent.AlarmChanged -> Triple("ALARM_CHANGED", event.alarm.priority.name, event.alarm.incidentId)
        is SimulationEvent.Trip -> Triple("TRIP", "", event.incidentId)
        is SimulationEvent.TelemetryGap -> Triple("TELEMETRY_GAP", event.active.toString(), null)
        is SimulationEvent.CorrelatedDeviation ->
            Triple("CORRELATED_DEVIATION", event.supportingSignals.joinToString(",") { it.id }, null)
        SimulationEvent.SessionInterrupted -> Triple("SESSION_INTERRUPTED", "", null)
        SimulationEvent.SessionCompleted -> Triple("SESSION_COMPLETED", "", null)
        is SimulationEvent.Sample -> error("Samples are written to the telemetry table")
    }
    return SimulationEventEntity(sessionId, sequence, at, kind, details, incidentId)
}
