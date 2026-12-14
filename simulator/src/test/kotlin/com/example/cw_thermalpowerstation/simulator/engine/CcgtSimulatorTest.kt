package com.example.cw_thermalpowerstation.simulator.engine

import com.example.cw_thermalpowerstation.simulator.model.Fault
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.ScenarioAction
import com.example.cw_thermalpowerstation.simulator.model.ScheduledAction
import com.example.cw_thermalpowerstation.simulator.model.SessionStatus
import com.example.cw_thermalpowerstation.simulator.model.Severity
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationEvent
import com.example.cw_thermalpowerstation.simulator.model.SimulationScenario
import com.example.cw_thermalpowerstation.simulator.model.SimulationSession
import java.time.Instant
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CcgtSimulatorTest {
    @Test
    fun `seed reproduces complete ordered archival stream and snapshots`() {
        val actions = listOf(
            ScheduledAction(1, ScenarioAction.Start()),
            ScheduledAction(12, ScenarioAction.SetLoad(400.0)),
            ScheduledAction(16, ScenarioAction.Stop),
        )
        val first = run(31, actions, 22)
        assertEquals(first, run(31, actions, 22))
        assertNotEquals(first.first, run(32, actions, 22).first)
        assertEquals((1L..first.first.size.toLong()).toList(), first.first.map { it.sequence })
        assertTrue(first.first.zipWithNext().all { (left, right) -> left.at <= right.at })
        assertEquals(
            listOf(OperatingMode.STARTING, OperatingMode.ON_LOAD, OperatingMode.ON_LOAD,
                OperatingMode.STOPPING, OperatingMode.STOPPED),
            first.first.mapNotNull { (it.event as? SimulationEvent.UnitChanged)?.unit?.mode },
        )
        assertEquals(11, first.second.last().latest.size)
        assertEquals(SessionStatus.INTERRUPTED, first.second.last().session.status)
    }

    @Test
    fun `four injected deviations create critical alarms and missing telemetry preserves them`() {
        val injections = mapOf(
            Fault.EXHAUST_OVERHEAT to Signal.GT_EXHAUST_TEMPERATURE,
            Fault.SHAFT_VIBRATION to Signal.SHAFT_VIBRATION,
            Fault.LOW_GAS_PRESSURE to Signal.GAS_PRESSURE,
            Fault.HIGH_NOX to Signal.NOX,
        )
        val actions = listOf(ScheduledAction(1, ScenarioAction.Start())) +
            injections.keys.map { ScheduledAction(11, ScenarioAction.Inject(it)) } +
            listOf(ScheduledAction(15, ScenarioAction.Inject(Fault.TELEMETRY_GAP)),
                ScheduledAction(20, ScenarioAction.Inject(Fault.TELEMETRY_GAP, false))) +
            injections.keys.map { ScheduledAction(20, ScenarioAction.Inject(it, false)) }
        val (events, snapshots) = run(9, actions, 24)
        val duringGap = snapshots[18]
        assertEquals(Instant.EPOCH.plusSeconds(14), duringGap.latest.getValue(Signal.NET_POWER).measuredAt)
        assertEquals(MeasurementQuality.STALE, duringGap.assessments.getValue(Signal.NET_POWER).quality)
        assertEquals(injections.values.toSet(), duringGap.activeAlarms.keys)
        assertTrue(duringGap.activeAlarms.values.all { it.priority == Severity.C })
        assertTrue(snapshots.last().activeAlarms.isEmpty())
        assertEquals(listOf(true, false),
            events.mapNotNull { (it.event as? SimulationEvent.TelemetryGap)?.active })
    }

    @Test
    fun `trip publishes an immediate distinct event even during a telemetry gap`() {
        val (events, snapshots) = run(9, listOf(
            ScheduledAction(1, ScenarioAction.Start()),
            ScheduledAction(11, ScenarioAction.Inject(Fault.TELEMETRY_GAP)),
            ScheduledAction(12, ScenarioAction.Inject(Fault.TRIP)),
            ScheduledAction(13, ScenarioAction.Inject(Fault.TRIP)),
            ScheduledAction(14, ScenarioAction.Inject(Fault.TELEMETRY_GAP, false)),
        ), 15)
        val trip = events.single { it.event is SimulationEvent.Trip }
        assertEquals(Instant.EPOCH.plusSeconds(12), trip.at)
        assertEquals(OperatingMode.TRIPPED, snapshots[11].unit.mode)
        assertEquals(3L, snapshots.last().unit.stateVersion)
        assertEquals(0.0, snapshots.last().latest.getValue(Signal.NET_POWER).value!!, 0.0)
        assertEquals(MeasurementQuality.NOT_APPLICABLE,
            snapshots.last().latest.getValue(Signal.NET_LHV_EFFICIENCY).quality)
    }

    private fun run(seed: Long, actions: List<ScheduledAction>, ticks: Int) = runBlocking {
        val simulator = CcgtSimulator(SimulationSession("session", SimulationScenario("test", actions), seed))
        val snapshots = List(ticks) {
            simulator.advance()
            simulator.state.value
        }
        simulator.interrupt()
        simulator.records.toList() to (snapshots + simulator.state.value)
    }
}
