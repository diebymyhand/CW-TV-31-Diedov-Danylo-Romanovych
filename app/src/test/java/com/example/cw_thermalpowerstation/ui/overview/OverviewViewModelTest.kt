package com.example.cw_thermalpowerstation.ui.overview

import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity
import com.example.cw_thermalpowerstation.data.model.SignalReading
import com.example.cw_thermalpowerstation.data.remote.ApiFailure
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.ui.components.description
import com.example.cw_thermalpowerstation.ui.components.observerMessage
import com.example.cw_thermalpowerstation.ui.testing.ConsoleViewModelTestFixture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OverviewViewModelTest : ConsoleViewModelTestFixture() {
    @Test
    fun overviewStartsLoadingAndShowsTelemetryAndWeatherFailure() = runTest(dispatcher) {
        val model = OverviewViewModel(data, clock).also(models::add)
        assertTrue(model.state.value.loading)
        data.unit.value = unit(5)
        data.sessions.value = listOf(data.session)
        runCurrent()
        assertFalse(model.state.value.loading)
        assertEquals(data.session, model.state.value.session)
        assertEquals(ApiFailure.Connection.description(), model.state.value.weatherError)

        val sample = TelemetryEntity(data.session.id, "ccgt-1", Signal.NET_POWER.id, 1, 640.0, "MW", "Net",
            null, null, at, at, "GOOD", "SIMULATED", false, null, null, null, null, null)
        val reading = SignalReading(sample, MeasurementQuality.GOOD, sample, false)
        data.samples.value = mapOf(Signal.NET_POWER to reading)
        runCurrent()
        assertEquals(reading, model.state.value.readings[Signal.NET_POWER])
    }

    @Test
    fun dispatcherSendsVersionedCommandsAndSeesStaleRejectionWhileObserverCannotSend() = runTest(dispatcher) {
        data.unit.value = unit(7)
        val model = OverviewViewModel(data, clock).also(models::add)
        runCurrent()
        model.setLoad("620,5", startup = true)
        assertTrue(model.state.value.busy)
        runCurrent()
        val start = data.commands.single()
        assertEquals(7L, start.expectedStateVersion)
        assertEquals(DispatchAction.Start(620.5), start.action)
        assertEquals(DispatcherRole.DISPATCHER, start.role)
        assertEquals("Команду виконано", model.state.value.feedback)

        data.unit.value = unit(9, OperatingMode.ON_LOAD)
        data.rejectNext = "STALE_STATE_VERSION"
        runCurrent()
        model.setLoad("530", startup = false)
        runCurrent()
        assertEquals(DispatchAction.SetLoad(530.0), data.commands.last().action)
        assertEquals(9L, data.commands.last().expectedStateVersion)
        assertTrue(model.state.value.feedback!!.contains("Стан блока вже змінився"))

        model.selectRole(DispatcherRole.OBSERVER)
        model.submit(DispatchAction.Stop)
        runCurrent()
        assertEquals(2, data.commands.size)
        assertEquals(observerMessage, model.state.value.feedback)
    }
}
