package com.example.cw_thermalpowerstation.data.repository

import com.example.cw_thermalpowerstation.data.model.ConsoleData
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport
import com.example.cw_thermalpowerstation.simulator.model.DispatcherCommand
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.Signal
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow

class RepositoryConsoleData(
    private val dispatch: DispatchRepository,
    private val telemetry: TelemetryRepository,
    private val alarmsRepository: AlarmRepository,
    private val shifts: ShiftRepository,
) : ConsoleData {
    override val role = MutableStateFlow(DispatcherRole.DISPATCHER)
    override val unit = dispatch.observeUnit()
    override val sessions = dispatch.observeSessions()
    override val live = dispatch.snapshot
    override val alarms = alarmsRepository.observeJournal("ccgt-1")

    override fun readings(sessionId: String) = telemetry.observeCurrent(sessionId)
    override fun history(sessionId: String, signal: Signal) = telemetry.observeRecentHistory(sessionId, signal)
    override fun incident(id: String) = alarmsRepository.observeIncident(id)
    override suspend fun execute(command: DispatcherCommand) = dispatch.execute(command)
    override suspend fun ambient(unitId: String) = shifts.ambient(unitId)
    override suspend fun schedule(unitId: String) = shifts.loadSchedule(unitId)
    override suspend fun report(id: String, sessionId: String, from: Instant, to: Instant, zone: ZoneId) =
        shifts.buildReportDetails(id, sessionId, from, to, zone)
    override suspend fun submit(report: ShiftReport) = shifts.submit(report)
}
