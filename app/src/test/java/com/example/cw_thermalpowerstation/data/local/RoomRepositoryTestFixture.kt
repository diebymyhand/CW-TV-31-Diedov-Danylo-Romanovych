package com.example.cw_thermalpowerstation.data.local

import androidx.room.Room
import com.example.cw_thermalpowerstation.data.model.CriticalIncident
import com.example.cw_thermalpowerstation.data.model.IncidentNotifier
import com.example.cw_thermalpowerstation.data.repository.AlarmRepository
import com.example.cw_thermalpowerstation.data.repository.DispatchRepository
import com.example.cw_thermalpowerstation.data.repository.TelemetryRepository
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.DispatcherCommand
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.Measurement
import com.example.cw_thermalpowerstation.simulator.model.MeasurementOrigin
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationScenario
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.robolectric.RuntimeEnvironment

abstract class RoomRepositoryTestFixture {
    protected val epoch = Instant.parse("2026-12-09T06:00:00Z")
    protected val clock = Clock.fixed(epoch, ZoneOffset.UTC)
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    protected val unitId = "ccgt-1"
    protected lateinit var db: CcgtDatabase
    protected lateinit var alarms: AlarmRepository
    protected lateinit var telemetry: TelemetryRepository
    protected lateinit var dispatch: DispatchRepository
    protected val delivered = mutableListOf<CriticalIncident>()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), CcgtDatabase::class.java).build()
        alarms = AlarmRepository(db, clock)
        telemetry = TelemetryRepository(db, alarms, IncidentNotifier {
            val incident = runBlocking { alarms.incident(it.id) }
            assertNotNull("Notification requires a committed incident", incident)
            delivered.add(it)
        }, clock)
        dispatch = DispatchRepository(db, telemetry, scope, clock)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    protected suspend fun startSession(scenario: SimulationScenario = SimulationScenario("baseline")): String {
        val result = dispatch.execute(command("session", DispatchAction.StartSession(scenario, 42), 0))
        assertEquals("ACCEPTED", result.status)
        return dispatch.snapshot.value!!.session.id
    }

    protected fun command(id: String, action: DispatchAction, version: Long) =
        DispatcherCommand(id, unitId, "operator", DispatcherRole.DISPATCHER, action, version, "key-$id", epoch)

    protected fun sample(session: String, signal: Signal, sequence: Long, second: Long, value: Double): Measurement {
        val at = epoch.plusSeconds(second)
        return Measurement(session, unitId, signal, value, signal.unit, signal.basis, at, at,
            MeasurementQuality.GOOD, MeasurementOrigin.SIMULATED, sequence)
    }
}
