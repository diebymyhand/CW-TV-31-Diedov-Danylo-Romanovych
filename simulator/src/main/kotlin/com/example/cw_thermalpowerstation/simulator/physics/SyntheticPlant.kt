package com.example.cw_thermalpowerstation.simulator.physics

import com.example.cw_thermalpowerstation.simulator.model.ControlProfile
import com.example.cw_thermalpowerstation.simulator.model.EmissionSample
import com.example.cw_thermalpowerstation.simulator.model.Fault
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.Signal
import java.time.Duration
import kotlin.random.Random

internal object SyntheticPlant {
    val ratedPower = checkNotNull(Signal.NET_POWER.netlReference)
    private val ratedFuelFlow = checkNotNull(Signal.GAS_FLOW.netlReference)
    private val ratedEfficiency = checkNotNull(Signal.NET_LHV_EFFICIENCY.netlReference)
    private val fuelLhv = ThermalPlantCalculator.netlFuelLhvMjPerKg

    fun expected(signal: Signal, trajectoryMw: Double, mode: OperatingMode): Double {
        val fraction = trajectoryMw / ratedPower
        val firing = mode == OperatingMode.STARTING || mode == OperatingMode.ON_LOAD ||
            mode == OperatingMode.STOPPING
        val rated = signal.netlReference ?: 0.0
        return when (signal) {
            Signal.NET_POWER -> trajectoryMw
            Signal.GAS_PRESSURE -> if (firing) rated else 0.0
            Signal.GAS_FLOW -> if (firing) rated * fraction.coerceAtLeast(0.12) else 0.0
            Signal.GT_EXHAUST_TEMPERATURE, Signal.STEAM_TEMPERATURE -> 20.0 + (rated - 20.0) * fraction
            Signal.SHAFT_VIBRATION -> if (firing) 25.0 + 15.0 * fraction else 0.0
            Signal.STEAM_PRESSURE -> rated * fraction
            Signal.NET_LHV_EFFICIENCY -> rated
            Signal.NOX -> if (firing) 24.0 else 0.0
            Signal.CO -> if (firing) 8.0 else 0.0
            Signal.CONDENSER_PRESSURE -> rated
        }
    }

    fun profile(
        signal: Signal,
        trajectoryMw: Double,
        measuredPowerMw: Double?,
        mode: OperatingMode,
    ): ControlProfile? {
        if (mode != OperatingMode.ON_LOAD) return null
        val loadMw = if (signal == Signal.GAS_FLOW) measuredPowerMw ?: trajectoryMw else trajectoryMw
        return ControlProfile(signal, mode, "Synthetic load profile", 1,
            expected(signal, loadMw, mode), scale(signal))
    }

    fun values(
        trajectoryMw: Double,
        mode: OperatingMode,
        faults: Set<Fault>,
        random: Random,
    ): Map<Signal, Double?> {
        val values = Signal.entries.associateWith { signal ->
            val baseline = expected(signal, trajectoryMw, mode)
            val noise = random.nextDouble(-0.25, 0.25) * scale(signal)
            val faultOffset = when (signal) {
                Signal.GAS_PRESSURE -> if (Fault.LOW_GAS_PRESSURE in faults) -0.9 else 0.0
                Signal.GT_EXHAUST_TEMPERATURE -> if (Fault.EXHAUST_OVERHEAT in faults) 60.0 else 0.0
                Signal.SHAFT_VIBRATION -> if (Fault.SHAFT_VIBRATION in faults) 35.0 else 0.0
                Signal.NOX -> if (Fault.HIGH_NOX in faults) 24.0 else 0.0
                else -> 0.0
            }
            val value = if (mode == OperatingMode.ON_LOAD) baseline + noise + faultOffset else baseline
            value.coerceAtLeast(0.0)
        }
        val efficiency = ThermalPlantCalculator.netEfficiency(
            values.getValue(Signal.NET_POWER), values.getValue(Signal.GAS_FLOW), fuelLhv, mode)
        return values + (Signal.NET_LHV_EFFICIENCY to efficiency.percent)
    }

    fun emission(signal: Signal, value: Double?, period: Duration): EmissionSample? {
        if ((signal != Signal.NOX && signal != Signal.CO) || value == null) return null
        // The synthetic exhaust is generated on the reference oxygen basis.
        return EmissionSample(value, value, 15.0, period, completeness = 1.0)
    }

    private fun scale(signal: Signal) = when (signal) {
        Signal.NET_POWER -> 5.0
        Signal.GAS_PRESSURE -> 0.15
        Signal.GAS_FLOW -> 1200.0
        Signal.GT_EXHAUST_TEMPERATURE -> 10.0
        Signal.SHAFT_VIBRATION -> 5.0
        Signal.STEAM_PRESSURE -> 0.3
        Signal.STEAM_TEMPERATURE -> 7.0
        Signal.NET_LHV_EFFICIENCY -> 0.75
        Signal.NOX -> 4.0
        Signal.CO -> 2.0
        Signal.CONDENSER_PRESSURE -> 0.5
    }
}
