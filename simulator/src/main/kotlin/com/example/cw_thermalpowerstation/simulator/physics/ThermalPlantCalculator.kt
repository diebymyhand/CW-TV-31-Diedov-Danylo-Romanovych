package com.example.cw_thermalpowerstation.simulator.physics

import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.Signal

enum class EfficiencyStatus { AVAILABLE, NOT_APPLICABLE, INVALID_INPUT }

data class NetEfficiency(val status: EfficiencyStatus, val percent: Double? = null)

object ThermalPlantCalculator {
    val netlFuelLhvMjPerKg: Double =
        checkNotNull(Signal.NET_POWER.netlReference) * 3600.0 /
            (checkNotNull(Signal.GAS_FLOW.netlReference) *
                checkNotNull(Signal.NET_LHV_EFFICIENCY.netlReference) / 100.0)

    /** Mass flow in kg/h times LHV in MJ/kg, converted from MJ/h to MW. */
    fun fuelPowerMw(fuelFlowKgPerHour: Double, lhvMjPerKg: Double): Double? {
        if (!fuelFlowKgPerHour.isFinite() || fuelFlowKgPerHour < 0.0 ||
            !lhvMjPerKg.isFinite() || lhvMjPerKg <= 0.0
        ) return null
        return (fuelFlowKgPerHour / 3600.0 * lhvMjPerKg).takeIf { it.isFinite() }
    }

    fun netEfficiency(
        netPowerMw: Double,
        fuelFlowKgPerHour: Double,
        lhvMjPerKg: Double,
        mode: OperatingMode,
    ): NetEfficiency {
        if (mode != OperatingMode.ON_LOAD || fuelFlowKgPerHour == 0.0) {
            return NetEfficiency(EfficiencyStatus.NOT_APPLICABLE)
        }
        val fuelPower = fuelPowerMw(fuelFlowKgPerHour, lhvMjPerKg)
        if (fuelPower == null || fuelPower <= 0.0 || !netPowerMw.isFinite()) {
            return NetEfficiency(EfficiencyStatus.INVALID_INPUT)
        }
        val percent = netPowerMw / fuelPower * 100.0
        return if (percent.isFinite()) NetEfficiency(EfficiencyStatus.AVAILABLE, percent)
        else NetEfficiency(EfficiencyStatus.INVALID_INPUT)
    }
}
