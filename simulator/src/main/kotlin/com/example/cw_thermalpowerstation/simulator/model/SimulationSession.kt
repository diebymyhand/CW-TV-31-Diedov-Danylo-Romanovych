package com.example.cw_thermalpowerstation.simulator.model

enum class SessionStatus { ACTIVE, INTERRUPTED, COMPLETED }

data class SimulationSession(
    val id: String,
    val scenario: SimulationScenario,
    val seed: Long,
    val status: SessionStatus = SessionStatus.ACTIVE,
)
