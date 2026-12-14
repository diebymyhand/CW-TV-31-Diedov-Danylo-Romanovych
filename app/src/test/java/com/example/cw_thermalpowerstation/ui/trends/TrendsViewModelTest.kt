package com.example.cw_thermalpowerstation.ui.trends

import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity
import com.example.cw_thermalpowerstation.data.remote.dto.LoadPoint
import com.example.cw_thermalpowerstation.simulator.model.Fault
import com.example.cw_thermalpowerstation.simulator.model.PowerUnit
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationScenario
import com.example.cw_thermalpowerstation.simulator.model.SimulationSession
import com.example.cw_thermalpowerstation.simulator.model.SimulationSnapshot
import com.example.cw_thermalpowerstation.ui.testing.ConsoleViewModelTestFixture
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrendsViewModelTest : ConsoleViewModelTestFixture() {
    private fun row(sequence: Long, value: Double) = TelemetryEntity(
        data.session.id, "ccgt-1", Signal.NET_POWER.id, sequence, value, "MW", "Net", null, null,
        at.plusSeconds(sequence), at.plusSeconds(sequence), "GOOD", "SIMULATED", false,
        null, null, null, null, null, controlExpected = 649.0, controlScale = 5.0,
    )

    @Test
    fun trendsMoveFromLoadingToChronologicalHistoryPlanAndGapFlag() = runTest(dispatcher) {
        // The DAO returns the newest rows first; the chart needs ascending time.
        data.historyRows = mapOf(Signal.NET_POWER to listOf(row(2, 650.0), row(1, 648.0)))
        data.plan = listOf(LoadPoint(at.toString(), 649.0))
        val model = TrendsViewModel(data).also(models::add)
        assertTrue(model.state.value.loading)
        runCurrent()
        assertFalse(model.state.value.loading)
        assertNull(model.state.value.session)
        assertTrue(model.state.value.history.isEmpty())

        data.sessions.value = listOf(data.session)
        runCurrent()
        val state = model.state.value
        assertFalse(state.loading)
        assertNull(state.error)
        assertEquals(data.session, state.session)
        assertEquals(trendSignals.toSet(), state.history.keys)
        assertEquals(listOf(1L, 2L), state.history.getValue(Signal.NET_POWER).map { it.sequenceNumber })
        assertEquals(data.plan, state.plan)
        assertFalse(state.gapActive)

        data.live.value = SimulationSnapshot(SimulationSession(data.session.id, SimulationScenario("t"), 42),
            PowerUnit(), at.plusSeconds(5), faults = setOf(Fault.TELEMETRY_GAP))
        runCurrent()
        assertTrue(model.state.value.gapActive)
        assertEquals(at.plusSeconds(5), model.state.value.liveTime)
    }

    @Test
    fun historyFailureEndsLoadingWithError() = runTest(dispatcher) {
        data.historyFailure = IOException("disk")
        data.sessions.value = listOf(data.session)
        val model = TrendsViewModel(data).also(models::add)
        runCurrent()
        assertFalse(model.state.value.loading)
        assertEquals("Не вдалося прочитати ряди телеметрії.", model.state.value.error)
    }
}
