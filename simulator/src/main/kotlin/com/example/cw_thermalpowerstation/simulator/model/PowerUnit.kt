package com.example.cw_thermalpowerstation.simulator.model

enum class OperatingMode { STOPPED, STARTING, ON_LOAD, STOPPING, TRIPPED }

data class PowerUnit(
    val id: String = "ccgt-1",
    val configuration: String = "H-class 1×1 single-shaft",
    val equipmentLinks: List<EquipmentLink> = listOf(
        EquipmentLink("fuel-supply", "gas-turbine"),
        EquipmentLink("gas-turbine", "hrsg"),
        EquipmentLink("hrsg", "steam-turbine"),
        EquipmentLink("steam-turbine", "condenser"),
        EquipmentLink("gas-turbine", "generator"),
        EquipmentLink("steam-turbine", "generator"),
    ),
    val mode: OperatingMode = OperatingMode.STOPPED,
    val stateVersion: Long = 0,
    val targetNetPowerMw: Double = 0.0,
)

data class EquipmentLink(val from: String, val to: String)
