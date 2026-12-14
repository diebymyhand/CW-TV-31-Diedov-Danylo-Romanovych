package com.example.cw_thermalpowerstation.simulator.physics

import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThermalPlantCalculatorTest {
    @Test
    fun `fuel thermal power and net LHV efficiency use mass flow in kilograms per hour`() {
        val lhv = 47.21
        val flow = 79_424.0
        assertEquals(1041.5575, ThermalPlantCalculator.fuelPowerMw(flow, lhv)!!, 0.001)
        val result = ThermalPlantCalculator.netEfficiency(649.0, flow, lhv, OperatingMode.ON_LOAD)
        assertEquals(EfficiencyStatus.AVAILABLE, result.status)
        assertEquals(62.3, result.percent!!, 0.05)
    }

    @Test
    fun `zero fuel flow and startup have no applicable efficiency`() {
        val zero = ThermalPlantCalculator.netEfficiency(649.0, 0.0, 47.21, OperatingMode.ON_LOAD)
        val startup = ThermalPlantCalculator.netEfficiency(0.0, 9000.0, 47.21, OperatingMode.STARTING)
        assertEquals(EfficiencyStatus.NOT_APPLICABLE, zero.status)
        assertEquals(EfficiencyStatus.NOT_APPLICABLE, startup.status)
        assertNull(zero.percent)
        assertNull(startup.percent)
    }

    @Test
    fun `invalid inputs cannot produce efficiency`() {
        assertNull(ThermalPlantCalculator.fuelPowerMw(-1.0, 47.21))
        val result = ThermalPlantCalculator.netEfficiency(Double.NaN, 3600.0, 47.21, OperatingMode.ON_LOAD)
        assertEquals(EfficiencyStatus.INVALID_INPUT, result.status)
        assertNull(result.percent)
    }
}
