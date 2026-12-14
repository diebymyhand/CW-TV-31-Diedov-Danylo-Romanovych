package com.example.cw_thermalpowerstation.data.repository

import android.app.Application
import com.example.cw_thermalpowerstation.data.local.RoomRepositoryTestFixture
import com.example.cw_thermalpowerstation.data.local.RoomSimulatorSource
import com.example.cw_thermalpowerstation.data.local.entity.StoredSessionStatus
import com.example.cw_thermalpowerstation.data.remote.ApiFailure
import com.example.cw_thermalpowerstation.data.remote.ApiResult
import com.example.cw_thermalpowerstation.data.remote.CcgtApiService
import com.example.cw_thermalpowerstation.data.remote.LocalSimulatorInterceptor
import com.example.cw_thermalpowerstation.simulator.model.Alarm
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.Fault
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.ScenarioAction
import com.example.cw_thermalpowerstation.simulator.model.ScheduledAction
import com.example.cw_thermalpowerstation.simulator.model.Severity
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationEvent
import com.example.cw_thermalpowerstation.simulator.model.SimulationRecord
import com.example.cw_thermalpowerstation.simulator.model.SimulationScenario
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomRepositoriesTest : RoomRepositoryTestFixture() {
    @Test
    fun commandsAreAtomicIdempotentAndRejectStaleVersionOrObserver() = runBlocking {
        val sessionId = startSession()
        val a = command("a", DispatchAction.Start(600.0), 1)
        val b = command("b", DispatchAction.Start(500.0), 1)
        val first = async { dispatch.execute(a) }
        val second = async { dispatch.execute(b) }
        val results = listOf(first.await(), second.await())
        val accepted = results.single { it.status == "ACCEPTED" }
        val original = if (accepted.id == a.id) a else b
        assertEquals("STALE_STATE_VERSION", results.single { it.status == "REJECTED" }.reason)
        assertEquals(accepted, dispatch.execute(original.copy(id = "retry", issuedAt = epoch.plusSeconds(1))))
        assertEquals("IDEMPOTENCY_CONFLICT",
            dispatch.execute(original.copy(id = "conflict", action = DispatchAction.Stop)).reason)
        assertEquals("ROLE_FORBIDDEN", dispatch.execute(
            command("observer", DispatchAction.Stop, 2).copy(role = DispatcherRole.OBSERVER),
        ).reason)
        assertEquals(2L, dispatch.snapshot.value!!.unit.stateVersion)
        repeat(3) { dispatch.advance() }
        assertEquals(OperatingMode.ON_LOAD.name, dispatch.observeUnit().first()!!.mode)
        assertEquals(3L, dispatch.observeUnit().first()!!.stateVersion)
        assertEquals(3, telemetry.observeHistory(sessionId, Signal.NET_POWER).first().size)
        assertEquals("ACCEPTED", dispatch.execute(command("load", DispatchAction.SetLoad(400.0), 3)).status)
        assertEquals(400.0, dispatch.snapshot.value!!.unit.targetNetPowerMw, 0.0)
        assertEquals("ACCEPTED", dispatch.execute(command("stop", DispatchAction.Stop, 4)).status)
        assertEquals("ACCEPTED", dispatch.execute(command("end", DispatchAction.StopSession, 5)).status)
        assertNull(dispatch.snapshot.value)
        assertEquals(StoredSessionStatus.COMPLETED, dispatch.observeSessions().first().single().status)
        assertEquals(7, dispatch.observeAudit().first().size)
    }

    @Test
    fun failedAuditWriteRollsBackUnitChangeAndAllowsRetry() = runBlocking {
        startSession()
        withContext(Dispatchers.IO) {
            db.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER fail_command BEFORE INSERT ON dispatch_audit WHEN NEW.id = 'start'
                BEGIN SELECT RAISE(ABORT, 'test rollback'); END
            """.trimIndent())
        }
        val start = command("start", DispatchAction.Start(600.0), 1)
        assertTrue(runCatching { dispatch.execute(start) }.isFailure)
        assertEquals(OperatingMode.STOPPED, dispatch.snapshot.value!!.unit.mode)
        assertEquals(1L, dispatch.observeUnit().first()!!.stateVersion)
        assertNull(db.ccgt().commandByKey(start.idempotencyKey))
        withContext(Dispatchers.IO) { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_command") }
        assertEquals("ACCEPTED", dispatch.execute(start).status)
    }

    @Test
    fun operatorTripIsVersionedAndArchivedOnNextSimulationTick() = runBlocking {
        startSession()
        assertEquals("ACCEPTED", dispatch.execute(command("start", DispatchAction.Start(600.0), 1)).status)
        repeat(3) { dispatch.advance() }
        assertEquals(OperatingMode.ON_LOAD, dispatch.snapshot.value!!.unit.mode)

        val request = command("trip", DispatchAction.InjectFault(Fault.TRIP), 3)
        val accepted = dispatch.execute(request)
        assertEquals("ACCEPTED", accepted.status)
        assertEquals(accepted, dispatch.execute(request))
        assertTrue(delivered.isEmpty())

        dispatch.advance()
        assertEquals(OperatingMode.TRIPPED, dispatch.snapshot.value!!.unit.mode)
        val incident = alarms.observeJournal(unitId).first().single { it.signalId == null }
        assertEquals(delivered.single().id, incident.incidentId)
        assertTrue(delivered.single().trip)
    }

    @Test
    fun operatorTripResetNormalizesTripIncidentWithoutTouchingAcknowledgment() = runBlocking {
        startSession()
        dispatch.execute(command("start", DispatchAction.Start(600.0), 1))
        repeat(3) { dispatch.advance() }
        dispatch.execute(command("trip", DispatchAction.InjectFault(Fault.TRIP), 3))
        dispatch.advance()
        val tripped = dispatch.observeUnit().first()!!
        assertEquals(OperatingMode.TRIPPED.name, tripped.mode)
        val trip = alarms.observeJournal(unitId).first().single { it.signalId == null }
        assertTrue(trip.isActive)
        assertNull(trip.normalizedAtUtc)

        val ack = dispatch.execute(command("ack", DispatchAction.Acknowledge(trip.incidentId), tripped.stateVersion))
        assertEquals("ACCEPTED", ack.status)
        assertTrue(alarms.incident(trip.incidentId)!!.isActive)

        val observer = dispatch.execute(command("observer-reset", DispatchAction.ResetTrip, tripped.stateVersion)
            .copy(role = DispatcherRole.OBSERVER))
        assertEquals("ROLE_FORBIDDEN", observer.reason)
        assertTrue(alarms.incident(trip.incidentId)!!.isActive)

        val reset = dispatch.execute(command("reset", DispatchAction.ResetTrip, tripped.stateVersion))
        assertEquals("ACCEPTED", reset.status)
        assertEquals(OperatingMode.STOPPED.name, dispatch.observeUnit().first()!!.mode)
        val closed = alarms.incident(trip.incidentId)!!
        assertFalse(closed.isActive)
        assertEquals(epoch, closed.normalizedAtUtc)
        assertTrue(closed.isAcknowledged)
        assertEquals("operator", closed.acknowledgedBy)
        assertEquals(epoch, closed.acknowledgedAtUtc)
        assertTrue(alarms.observeActive(unitId).first().none { it.signalId == null })
    }

    @Test
    fun scenarioTripResetIsArchivedAndNormalizesUnacknowledgedTrip() = runBlocking {
        startSession(SimulationScenario("trip-reset", listOf(
            ScheduledAction(1, ScenarioAction.Start(600.0)),
            ScheduledAction(5, ScenarioAction.Inject(Fault.TRIP)),
            ScheduledAction(7, ScenarioAction.ResetTrip),
        )))
        repeat(6) { dispatch.advance() }
        val trip = alarms.observeJournal(unitId).first().single { it.signalId == null }
        assertTrue(trip.isActive)
        assertEquals(epoch.plusSeconds(5), trip.activatedAtUtc)
        assertEquals(delivered.single { it.trip }.id, trip.incidentId)

        dispatch.advance()
        assertEquals(OperatingMode.STOPPED.name, dispatch.observeUnit().first()!!.mode)
        val closed = alarms.incident(trip.incidentId)!!
        assertFalse(closed.isActive)
        assertFalse(closed.isAcknowledged)
        assertNull(closed.acknowledgedBy)
        assertEquals(epoch.plusSeconds(7), closed.normalizedAtUtc)
        assertEquals(1, delivered.count { it.trip })
    }

    @Test
    fun restartInterruptsOnlyActiveSessionsAndRetainsPriorAudit() = runBlocking {
        val session = startSession()
        val result = dispatch.execute(command("start", DispatchAction.Start(600.0), 1))
        val restored = DispatchRepository(db, telemetry, scope, clock)
        restored.recoverAfterRestart()
        restored.recoverAfterRestart()
        assertNull(restored.snapshot.value)
        val row = restored.observeSessions().first().single()
        assertEquals(session, row.id)
        assertEquals(StoredSessionStatus.INTERRUPTED, row.status)
        assertEquals(epoch, row.endedAtUtc)
        assertEquals(OperatingMode.STOPPED.name, restored.observeUnit().first()!!.mode)
        assertEquals(3L, restored.observeUnit().first()!!.stateVersion)
        assertEquals(result, restored.execute(command("start", DispatchAction.Start(600.0), 1)))
    }

    @Test
    fun alarmAcknowledgmentAndCriticalOrTripDeliveriesAreIndependentAndDurable() = runBlocking {
        val session = startSession()
        val warning = Alarm("incident", 1, Signal.NOX, "above threshold", Severity.W, epoch)
        val warnRecord = SimulationRecord(session, 1, epoch, SimulationEvent.AlarmChanged(warning))
        telemetry.archive(listOf(warnRecord))
        assertTrue(delivered.isEmpty())
        assertTrue(alarms.acknowledge(warning.incidentId, "operator"))
        assertFalse(alarms.acknowledge(warning.incidentId, "second operator"))
        val active = alarms.observeActive(unitId).first().single()
        assertTrue(active.isActive)
        assertTrue(active.isAcknowledged)
        assertEquals(epoch, active.acknowledgedAtUtc)
        assertEquals("operator", active.acknowledgedBy)

        val critical = SimulationRecord(session, 2, epoch.plusSeconds(1),
            SimulationEvent.AlarmChanged(warning.copy(priority = Severity.C)))
        val trip = SimulationRecord(session, 3, epoch.plusSeconds(2), SimulationEvent.Trip("trip"))
        telemetry.archive(listOf(critical, trip))
        telemetry.archive(listOf(warnRecord, critical, trip))
        assertEquals(listOf("incident", "trip"), delivered.map { it.id })
        assertTrue(delivered.last().trip)
        telemetry.archive(listOf(SimulationRecord(session, 4, epoch.plusSeconds(3),
            SimulationEvent.AlarmChanged(warning.copy(active = false, normalizedAt = epoch.plusSeconds(3))))))
        val normalized = alarms.incident("incident")!!
        assertFalse(normalized.isActive)
        assertTrue(normalized.isAcknowledged)
        assertEquals("operator", normalized.acknowledgedBy)
        assertEquals(listOf("trip"), alarms.observeActive(unitId).first().map { it.incidentId })
        assertEquals(2, alarms.observeJournal(unitId).first().size)
    }

    @Test
    fun realRetrofitUsesLocalRoomScheduleWeatherAndReportReceipts() = runBlocking {
        val scenario = SimulationScenario("weather", listOf(
            ScheduledAction(2, ScenarioAction.Start(525.0)),
            ScheduledAction(11, ScenarioAction.Inject(Fault.TELEMETRY_GAP)),
        ), ambientTemperatureC = 22.0, ambientPressureKpa = 99.8)
        val sessionId = startSession(scenario)
        val local = LocalSimulatorInterceptor(RoomSimulatorSource(db, clock))
        val api = CcgtApiService.create("https://ccgt.invalid/", local)
        val repo = ShiftRepository(db, api)
        val schedule = api.loadSchedule(unitId)
        assertEquals(sessionId, schedule.sessionId)
        assertEquals(listOf(0.0, 525.0), schedule.points.map { it.targetMw })
        assertEquals(epoch.plusSeconds(2).toString(), schedule.points.last().atUtc)
        assertEquals(22.0, api.ambient(unitId).temperatureC, 0.0)
        assertEquals(99.8, api.ambient(unitId).pressureKpa, 0.0)

        for (second in listOf(0L, 1L, 2L, 8L, 9L, 10L)) {
            telemetry.record(sample(sessionId, Signal.NET_POWER, second, second, 649.0))
            telemetry.record(sample(sessionId, Signal.GAS_FLOW, second, second, 79_424.0))
        }
        val report = repo.buildReport("shift", sessionId, epoch, epoch.plusSeconds(10), ZoneId.of("Europe/Kyiv"))!!
        assertEquals(649.0 * 4 / 3600, report.energyMwh, 1e-9)
        assertEquals(79_424.0 * 4 / 3600, report.fuelKg, 1e-9)
        assertEquals(62.3, report.netLhvEfficiencyPercent!!, 1e-9)
        assertEquals(0.4, report.completeness, 1e-9)
        val receipt = (repo.submit(report) as ApiResult.Success).value
        assertEquals("ACCEPTED_LOCALLY", receipt.status)
        assertEquals(receipt, (repo.submit(report) as ApiResult.Success).value)
        assertEquals(receipt.reportId, repo.receipt("shift")!!.reportId)
        assertEquals(ApiResult.Failure(ApiFailure.Http(409, ApiFailure.HttpKind.CONFLICT, false)),
            repo.submit(report.copy(fuelKg = 100.0)))
        assertEquals(ApiResult.Failure(ApiFailure.Http(400, ApiFailure.HttpKind.INVALID_REQUEST, false)),
            repo.submit(report.copy(toUtc = report.fromUtc)))
        assertEquals(ApiResult.Failure(ApiFailure.Http(404, ApiFailure.HttpKind.NOT_FOUND, false)),
            repo.loadSchedule("unknown"))
    }
}
