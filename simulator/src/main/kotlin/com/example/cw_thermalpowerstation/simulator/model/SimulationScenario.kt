package com.example.cw_thermalpowerstation.simulator.model

enum class Fault { EXHAUST_OVERHEAT, SHAFT_VIBRATION, LOW_GAS_PRESSURE, HIGH_NOX, TELEMETRY_GAP, TRIP }

sealed interface ScenarioAction {
    data class Start(val targetMw: Double = 649.0) : ScenarioAction
    data class SetLoad(val targetMw: Double) : ScenarioAction
    data object Stop : ScenarioAction
    data object ResetTrip : ScenarioAction
    data class Inject(val fault: Fault, val enabled: Boolean = true) : ScenarioAction
}

data class ScheduledAction(val tick: Long, val action: ScenarioAction) {
    init {
        require(tick > 0)
    }
}

data class SimulationScenario(
    val id: String,
    val actions: List<ScheduledAction> = emptyList(),
    val ambientTemperatureC: Double = 15.0,
    val ambientPressureKpa: Double = 101.325,
) {
    init {
        require(ambientTemperatureC.isFinite() && ambientTemperatureC > -273.15)
        require(ambientPressureKpa.isFinite() && ambientPressureKpa > 0.0)
    }
}
