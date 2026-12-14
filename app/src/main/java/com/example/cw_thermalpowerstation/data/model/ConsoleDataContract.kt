package com.example.cw_thermalpowerstation.data.model

import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity
import com.example.cw_thermalpowerstation.data.local.entity.CommandEntity
import com.example.cw_thermalpowerstation.data.local.entity.PowerUnitEntity
import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity
import com.example.cw_thermalpowerstation.data.remote.ApiResult
import com.example.cw_thermalpowerstation.data.remote.dto.AmbientConditions
import com.example.cw_thermalpowerstation.data.remote.dto.LoadSchedule
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReceipt
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport
import com.example.cw_thermalpowerstation.simulator.model.DispatcherCommand
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationSnapshot
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface ConsoleData {
    val role: MutableStateFlow<DispatcherRole>
    val unit: Flow<PowerUnitEntity?>
    val sessions: Flow<List<SessionEntity>>
    val live: StateFlow<SimulationSnapshot?>
    val alarms: Flow<List<AlarmEntity>>
    fun readings(sessionId: String): Flow<Map<Signal, SignalReading>>
    fun history(sessionId: String, signal: Signal): Flow<List<TelemetryEntity>>
    fun incident(id: String): Flow<AlarmEntity?>
    suspend fun execute(command: DispatcherCommand): CommandEntity
    suspend fun ambient(unitId: String): ApiResult<AmbientConditions>
    suspend fun schedule(unitId: String): ApiResult<LoadSchedule>
    suspend fun report(id: String, sessionId: String, from: Instant, to: Instant, zone: ZoneId): ShiftReportDetails?
    suspend fun submit(report: ShiftReport): ApiResult<ShiftReceipt>
}
