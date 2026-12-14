package com.example.cw_thermalpowerstation.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity
import com.example.cw_thermalpowerstation.data.local.entity.CommandEntity
import com.example.cw_thermalpowerstation.data.local.entity.PowerUnitEntity
import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.local.entity.ShiftReceiptEntity
import com.example.cw_thermalpowerstation.data.local.entity.SimulationEventEntity
import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity
import java.time.Instant
import kotlinx.coroutines.flow.Flow

@Dao
interface CcgtDao {
    @Query("SELECT * FROM power_units WHERE id = :id")
    fun observeUnit(id: String): Flow<PowerUnitEntity?>

    @Query("SELECT * FROM power_units WHERE id = :id")
    suspend fun unit(id: String): PowerUnitEntity?

    @Upsert
    suspend fun putUnit(unit: PowerUnitEntity)

    @Query("SELECT DISTINCT unitId FROM simulation_sessions WHERE status = 'ACTIVE'")
    suspend fun unitsWithActiveSessions(): List<String>

    @Query("UPDATE simulation_sessions SET status = 'INTERRUPTED', endedAtUtc = :at WHERE status = 'ACTIVE'")
    suspend fun interruptActiveSessions(at: Instant)

    @Insert
    suspend fun insertSession(session: SessionEntity)

    @Query("SELECT * FROM simulation_sessions WHERE id = :id")
    suspend fun session(id: String): SessionEntity?

    @Query("SELECT * FROM simulation_sessions WHERE unitId = :unitId ORDER BY startedAtUtc DESC, rowid DESC LIMIT 1")
    suspend fun latestSession(unitId: String): SessionEntity?

    @Query("SELECT * FROM simulation_sessions WHERE unitId = :unitId ORDER BY startedAtUtc DESC, rowid DESC")
    fun observeSessions(unitId: String): Flow<List<SessionEntity>>

    @Update
    suspend fun updateSession(session: SessionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMeasurement(measurement: TelemetryEntity): Long

    @Query("""
        SELECT * FROM telemetry WHERE sessionId = :sessionId AND signalId = :signalId
        ORDER BY measuredAtUtc DESC, sequenceNumber DESC LIMIT 1
    """)
    suspend fun newestMeasurement(sessionId: String, signalId: String): TelemetryEntity?

    @Query("""
        SELECT * FROM telemetry WHERE sessionId = :sessionId AND signalId = :signalId
        ORDER BY measuredAtUtc, sequenceNumber
    """)
    fun observeHistory(sessionId: String, signalId: String): Flow<List<TelemetryEntity>>

    @Query("""
        SELECT * FROM telemetry WHERE sessionId = :sessionId AND signalId = :signalId
        ORDER BY measuredAtUtc DESC, sequenceNumber DESC LIMIT 900
    """)
    fun observeRecentHistory(sessionId: String, signalId: String): Flow<List<TelemetryEntity>>

    @Query("""
        WITH session_signals AS (
            SELECT DISTINCT signalId FROM telemetry WHERE sessionId = :sessionId
        )
        SELECT * FROM telemetry WHERE rowId IN (
            SELECT (
                SELECT candidate.rowId FROM telemetry AS candidate
                WHERE candidate.sessionId = :sessionId AND candidate.signalId = session_signals.signalId
                ORDER BY candidate.measuredAtUtc DESC, candidate.sequenceNumber DESC LIMIT 1
            ) FROM session_signals
            UNION ALL
            SELECT (
                SELECT candidate.rowId FROM telemetry AS candidate
                WHERE candidate.sessionId = :sessionId AND candidate.signalId = session_signals.signalId
                    AND candidate.quality = 'GOOD' AND candidate.isLate = 0
                ORDER BY candidate.measuredAtUtc DESC, candidate.sequenceNumber DESC LIMIT 1
            ) FROM session_signals
        )
        ORDER BY measuredAtUtc DESC, sequenceNumber DESC
    """)
    fun observeLatestReadings(sessionId: String): Flow<List<TelemetryEntity>>

    @Query("""
        SELECT * FROM telemetry WHERE sessionId = :sessionId
            AND signalId IN ('net_power', 'gas_flow') AND quality = 'GOOD'
            AND measuredAtUtc BETWEEN :from AND :to
        ORDER BY measuredAtUtc, sequenceNumber
    """)
    suspend fun reportMeasurements(sessionId: String, from: Instant, to: Instant): List<TelemetryEntity>

    @Query("SELECT * FROM alarms WHERE incidentId = :incidentId")
    suspend fun alarm(incidentId: String): AlarmEntity?

    @Query("SELECT * FROM alarms WHERE incidentId = :incidentId")
    fun observeIncident(incidentId: String): Flow<AlarmEntity?>

    @Query("SELECT * FROM alarms WHERE unitId = :unitId ORDER BY activatedAtUtc DESC, incidentId DESC")
    fun observeAlarms(unitId: String): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE unitId = :unitId AND isActive = 1 ORDER BY activatedAtUtc DESC, incidentId DESC")
    fun observeActiveAlarms(unitId: String): Flow<List<AlarmEntity>>

    @Upsert
    suspend fun putAlarm(alarm: AlarmEntity)

    @Query("""
        UPDATE alarms SET isAcknowledged = 1, acknowledgedBy = :author, acknowledgedAtUtc = :at
        WHERE incidentId = :incidentId AND isAcknowledged = 0
    """)
    suspend fun acknowledge(incidentId: String, author: String, at: Instant): Int

    /** Trip incidents have no signal; acknowledgment columns are intentionally untouched. */
    @Query("""
        UPDATE alarms SET isActive = 0, normalizedAtUtc = :at
        WHERE unitId = :unitId AND signalId IS NULL AND isActive = 1
    """)
    suspend fun normalizeTrips(unitId: String, at: Instant): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvent(event: SimulationEventEntity): Long

    @Query("""
        SELECT * FROM simulation_events WHERE sessionId = :sessionId AND atUtc >= :from AND atUtc < :to
        ORDER BY atUtc, sequenceNumber
    """)
    suspend fun events(sessionId: String, from: Instant, to: Instant): List<SimulationEventEntity>

    @Query("SELECT * FROM dispatch_audit WHERE idempotencyKey = :key")
    suspend fun commandByKey(key: String): CommandEntity?

    @Query("SELECT * FROM dispatch_audit WHERE id = :id")
    suspend fun command(id: String): CommandEntity?

    @Insert
    suspend fun insertCommand(command: CommandEntity)

    @Query("SELECT * FROM dispatch_audit WHERE unitId = :unitId ORDER BY issuedAtUtc, rowid")
    fun observeCommands(unitId: String): Flow<List<CommandEntity>>

    @Query("SELECT * FROM shift_receipts WHERE reportId = :reportId")
    suspend fun receipt(reportId: String): ShiftReceiptEntity?

    @Insert
    suspend fun insertReceipt(receipt: ShiftReceiptEntity)
}
