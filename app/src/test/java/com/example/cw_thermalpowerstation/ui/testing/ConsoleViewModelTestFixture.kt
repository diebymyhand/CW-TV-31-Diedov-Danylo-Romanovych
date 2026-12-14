package com.example.cw_thermalpowerstation.ui.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity
import com.example.cw_thermalpowerstation.data.local.entity.CommandEntity
import com.example.cw_thermalpowerstation.data.local.entity.PowerUnitEntity
import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.local.entity.StoredSessionStatus
import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity
import com.example.cw_thermalpowerstation.data.model.ConsoleData
import com.example.cw_thermalpowerstation.data.model.ShiftReportDetails
import com.example.cw_thermalpowerstation.data.model.SignalReading
import com.example.cw_thermalpowerstation.data.remote.ApiFailure
import com.example.cw_thermalpowerstation.data.remote.ApiResult
import com.example.cw_thermalpowerstation.data.remote.dto.AmbientConditions
import com.example.cw_thermalpowerstation.data.remote.dto.LoadSchedule
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReceipt
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport
import com.example.cw_thermalpowerstation.simulator.model.CommandStatus
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.DispatcherCommand
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.PowerUnit
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationSnapshot
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import com.example.cw_thermalpowerstation.data.remote.dto.LoadPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before

@OptIn(ExperimentalCoroutinesApi::class)
abstract class ConsoleViewModelTestFixture {
    protected val at = Instant.parse("2026-12-09T06:00:00Z")
    protected val clock = Clock.fixed(at.plusSeconds(300), ZoneOffset.UTC)
    protected val dispatcher = StandardTestDispatcher()
    protected val models = mutableListOf<ViewModel>()
    protected val data = FakeConsole(at)

    @Before fun installMain() { Dispatchers.setMain(dispatcher) }

    @After fun resetMain() {
        models.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    protected fun unit(version: Long, mode: OperatingMode = OperatingMode.STOPPED) =
        PowerUnitEntity.from(PowerUnit(stateVersion = version, mode = mode))
}

class FakeConsole(private val at: Instant) : ConsoleData {
    val session = SessionEntity("session", "ccgt-1", "Тест", 42, StoredSessionStatus.ACTIVE, at,
        plannedLoadsJson = "[]", ambientTemperatureC = 15.0, ambientPressureKpa = 101.325)
    override val role = MutableStateFlow(DispatcherRole.DISPATCHER)
    override val unit = MutableStateFlow<PowerUnitEntity?>(null)
    override val sessions = MutableStateFlow<List<SessionEntity>>(emptyList())
    override val live = MutableStateFlow<SimulationSnapshot?>(null)
    override val alarms = MutableStateFlow<List<AlarmEntity>>(emptyList())
    val samples = MutableStateFlow<Map<Signal, SignalReading>>(emptyMap())
    val commands = mutableListOf<DispatcherCommand>()
    val sent = mutableListOf<ShiftReport>()
    var rejectNext: String? = null
    var historyFailure: Exception? = null
    var historyRows: Map<Signal, List<TelemetryEntity>> = emptyMap()
    var plan: List<LoadPoint> = emptyList()

    override fun readings(sessionId: String) = samples
    override fun history(sessionId: String, signal: Signal): Flow<List<TelemetryEntity>> =
        historyFailure?.let { failure -> flow { throw failure } } ?: flowOf(historyRows[signal].orEmpty())
    override fun incident(id: String) = alarms.map { list -> list.find { it.incidentId == id } }
    override suspend fun ambient(unitId: String): ApiResult<AmbientConditions> = ApiResult.Failure(ApiFailure.Connection)
    override suspend fun schedule(unitId: String): ApiResult<LoadSchedule> =
        ApiResult.Success(LoadSchedule(unitId, session.id, plan, true))

    override suspend fun execute(command: DispatcherCommand): CommandEntity {
        commands.add(command)
        val action = command.action
        if (action is DispatchAction.Acknowledge) {
            alarms.value = alarms.value.map { alarm ->
                if (alarm.incidentId == action.incidentId) alarm.copy(
                    isAcknowledged = true, acknowledgedBy = command.author, acknowledgedAtUtc = command.issuedAt,
                ) else alarm
            }
        }
        val reason = rejectNext.also { rejectNext = null }
        return CommandEntity(command.id, command.unitId, command.role.name, command.author,
            action.javaClass.simpleName, "{}", command.expectedStateVersion, command.idempotencyKey,
            (if (reason == null) CommandStatus.ACCEPTED else CommandStatus.REJECTED).name,
            command.issuedAt, command.issuedAt, reason, null, null)
    }

    override suspend fun report(id: String, sessionId: String, from: Instant, to: Instant, zone: ZoneId) =
        ShiftReportDetails(ShiftReport(id, session.unitId, sessionId, from.toString(), to.toString(),
            zone.id, 10.0, 1200.0, 62.0, 0.80, emptyList(), true), emptyList())

    override suspend fun submit(report: ShiftReport): ApiResult<ShiftReceipt> {
        sent.add(report)
        return ApiResult.Success(ShiftReceipt(report.reportId, "ACCEPTED_LOCALLY", at.toString()))
    }
}
