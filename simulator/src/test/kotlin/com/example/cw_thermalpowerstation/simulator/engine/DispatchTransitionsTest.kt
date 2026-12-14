package com.example.cw_thermalpowerstation.simulator.engine

import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.Fault
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.PowerUnit
import com.example.cw_thermalpowerstation.simulator.model.ScenarioAction
import com.example.cw_thermalpowerstation.simulator.model.ScheduledAction
import com.example.cw_thermalpowerstation.simulator.model.SimulationEvent
import com.example.cw_thermalpowerstation.simulator.model.SimulationScenario
import com.example.cw_thermalpowerstation.simulator.model.SimulationSession
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DispatchTransitionsTest {
    private fun unit(mode: OperatingMode, version: Long = 4, target: Double = 0.0) =
        PowerUnit(mode = mode, stateVersion = version, targetNetPowerMw = target)

    @Test
    fun `start accepts only a stopped unit and the 12 to 100 percent load range`() {
        val started = unit(OperatingMode.STOPPED).planTransition(DispatchAction.Start(649.0))!!
        assertEquals(OperatingMode.STARTING, started.mode)
        assertEquals(649.0, started.targetNetPowerMw, 0.0)
        assertEquals(5L, started.stateVersion)
        assertEquals(OperatingMode.STARTING,
            unit(OperatingMode.STOPPED).planTransition(DispatchAction.Start(649.0 * 0.12))!!.mode)
        assertNull(unit(OperatingMode.STOPPED).planTransition(DispatchAction.Start(77.0)))
        assertNull(unit(OperatingMode.STOPPED).planTransition(DispatchAction.Start(649.1)))
        assertNull(unit(OperatingMode.STOPPED).planTransition(DispatchAction.Start(Double.NaN)))
        OperatingMode.entries.filter { it != OperatingMode.STOPPED }.forEach { mode ->
            assertNull(unit(mode).planTransition(DispatchAction.Start(600.0)))
        }
    }

    @Test
    fun `load change is limited to on-load operation`() {
        val changed = unit(OperatingMode.ON_LOAD, target = 649.0).planTransition(DispatchAction.SetLoad(400.0))!!
        assertEquals(OperatingMode.ON_LOAD, changed.mode)
        assertEquals(400.0, changed.targetNetPowerMw, 0.0)
        assertEquals(5L, changed.stateVersion)
        OperatingMode.entries.filter { it != OperatingMode.ON_LOAD }.forEach { mode ->
            assertNull(unit(mode).planTransition(DispatchAction.SetLoad(400.0)))
        }
    }

    @Test
    fun `stop unloads starting or loaded units and reset clears only a trip`() {
        listOf(OperatingMode.STARTING, OperatingMode.ON_LOAD).forEach { mode ->
            val stopping = unit(mode, target = 600.0).planTransition(DispatchAction.Stop)!!
            assertEquals(OperatingMode.STOPPING, stopping.mode)
            assertEquals(0.0, stopping.targetNetPowerMw, 0.0)
        }
        listOf(OperatingMode.STOPPED, OperatingMode.STOPPING, OperatingMode.TRIPPED).forEach { mode ->
            assertNull(unit(mode).planTransition(DispatchAction.Stop))
        }
        assertEquals(OperatingMode.STOPPED, unit(OperatingMode.TRIPPED).planTransition(DispatchAction.ResetTrip)!!.mode)
        OperatingMode.entries.filter { it != OperatingMode.TRIPPED }.forEach { mode ->
            assertNull(unit(mode).planTransition(DispatchAction.ResetTrip))
        }
        assertNull(unit(OperatingMode.ON_LOAD).planTransition(DispatchAction.InjectFault(Fault.TRIP)))
    }

    @Test
    fun `scenario trip and reset produce a versioned TRIPPED then STOPPED sequence`() = runBlocking {
        val simulator = CcgtSimulator(SimulationSession("s", SimulationScenario("trip", listOf(
            ScheduledAction(1, ScenarioAction.Start()),
            ScheduledAction(5, ScenarioAction.Inject(Fault.TRIP)),
            ScheduledAction(6, ScenarioAction.ResetTrip),
            ScheduledAction(7, ScenarioAction.ResetTrip),
        )), seed = 1))
        repeat(8) { simulator.advance() }
        simulator.interrupt()
        val changes = simulator.records.toList().mapNotNull { (it.event as? SimulationEvent.UnitChanged)?.unit }
        assertEquals(
            listOf(OperatingMode.STARTING, OperatingMode.ON_LOAD, OperatingMode.TRIPPED, OperatingMode.STOPPED),
            changes.map { it.mode },
        )
        assertEquals((1L..4L).toList(), changes.map { it.stateVersion })
    }
}
