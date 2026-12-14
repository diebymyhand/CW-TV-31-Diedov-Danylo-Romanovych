package com.example.cw_thermalpowerstation.ui.alarms

import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.ui.components.observerMessage
import com.example.cw_thermalpowerstation.ui.testing.ConsoleViewModelTestFixture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlarmsViewModelTest : ConsoleViewModelTestFixture() {
    @Test
    fun incidentStateObservesAcknowledgmentWithoutRemovingActiveState() = runTest(dispatcher) {
        data.unit.value = unit(4)
        val alarm = AlarmEntity("incident:5", data.session.id, "ccgt-1", 1, Signal.SHAFT_VIBRATION.id,
            "D=5", "C", at)
        data.alarms.value = listOf(alarm)
        val model = AlarmsViewModel(data, alarm.incidentId, clock).also(models::add)
        assertTrue(model.state.value.loading)
        runCurrent()
        assertFalse(model.state.value.incident!!.isAcknowledged)
        model.acknowledge()
        runCurrent()
        val after = model.state.value.incident!!
        assertTrue(after.isActive)
        assertTrue(after.isAcknowledged)
        assertEquals("Навчальний диспетчер", after.acknowledgedBy)
        assertEquals(clock.instant(), after.acknowledgedAtUtc)
    }

    @Test
    fun observerCannotAcknowledgeAndJournalStaysUnchanged() = runTest(dispatcher) {
        data.unit.value = unit(4)
        val alarm = AlarmEntity("incident:7", data.session.id, "ccgt-1", 1, Signal.NOX.id, "D=5", "C", at)
        data.alarms.value = listOf(alarm)
        data.role.value = DispatcherRole.OBSERVER
        val journal = AlarmsViewModel(data, clock = clock).also(models::add)
        val model = AlarmsViewModel(data, alarm.incidentId, clock).also(models::add)
        runCurrent()
        assertEquals(listOf(alarm), journal.state.value.entries)
        assertEquals(DispatcherRole.OBSERVER, model.state.value.role)
        model.acknowledge()
        runCurrent()
        assertTrue(data.commands.isEmpty())
        assertEquals(observerMessage, model.state.value.feedback)
        assertFalse(model.state.value.incident!!.isAcknowledged)
        assertTrue(model.state.value.incident!!.isActive)
    }
}
