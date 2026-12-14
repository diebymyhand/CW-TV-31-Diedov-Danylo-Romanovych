package com.example.cw_thermalpowerstation.simulator.model

import java.time.Instant

enum class DispatcherRole { DISPATCHER, OBSERVER }
enum class CommandStatus { PENDING, ACCEPTED, REJECTED }

sealed interface DispatchAction {
    data class Start(val targetNetPowerMw: Double) : DispatchAction
    data class SetLoad(val targetNetPowerMw: Double) : DispatchAction
    data object Stop : DispatchAction
    data object ResetTrip : DispatchAction
    data class StartSession(val scenario: SimulationScenario, val seed: Long) : DispatchAction
    data object StopSession : DispatchAction
    data class InjectFault(val fault: Fault, val enabled: Boolean = true) : DispatchAction
    data class Acknowledge(val incidentId: String) : DispatchAction
}

data class DispatcherCommand(
    val id: String,
    val unitId: String,
    val author: String,
    val role: DispatcherRole,
    val action: DispatchAction,
    val expectedStateVersion: Long,
    val idempotencyKey: String,
    val issuedAt: Instant,
    val status: CommandStatus = CommandStatus.PENDING,
    val resolvedAt: Instant? = null,
    val reason: String? = null,
    val relatedIncidentId: String? = null,
)
