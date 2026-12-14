package com.example.cw_thermalpowerstation.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.cw_thermalpowerstation.simulator.model.EquipmentLink
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.PowerUnit
import com.google.gson.Gson
import java.time.Instant

@Entity(tableName = "power_units")
data class PowerUnitEntity(
    @PrimaryKey val id: String,
    val configuration: String,
    val equipmentLinksJson: String,
    val mode: String,
    val stateVersion: Long,
    val targetNetPowerMw: Double,
) {
    fun toDomain(): PowerUnit = PowerUnit(
        id, configuration, Gson().fromJson(equipmentLinksJson, Array<EquipmentLink>::class.java).toList(),
        OperatingMode.valueOf(mode), stateVersion, targetNetPowerMw,
    )

    companion object {
        fun from(unit: PowerUnit) = PowerUnitEntity(
            unit.id, unit.configuration, Gson().toJson(unit.equipmentLinks),
            unit.mode.name, unit.stateVersion, unit.targetNetPowerMw,
        )
    }
}

enum class StoredSessionStatus { ACTIVE, INTERRUPTED, COMPLETED }

@Entity(
    tableName = "simulation_sessions",
    foreignKeys = [ForeignKey(entity = PowerUnitEntity::class, parentColumns = ["id"], childColumns = ["unitId"])],
    indices = [Index("unitId", "status")],
)
data class SessionEntity(
    @PrimaryKey val id: String,
    val unitId: String,
    val scenarioId: String,
    val seed: Long,
    val status: StoredSessionStatus,
    val startedAtUtc: Instant,
    val endedAtUtc: Instant? = null,
    val plannedLoadsJson: String,
    val ambientTemperatureC: Double,
    val ambientPressureKpa: Double,
)

@Entity(
    tableName = "telemetry",
    foreignKeys = [ForeignKey(entity = SessionEntity::class, parentColumns = ["id"], childColumns = ["sessionId"])],
    indices = [
        Index(value = ["sessionId", "signalId", "sequenceNumber"], unique = true),
        Index(value = ["sessionId", "signalId", "measuredAtUtc", "sequenceNumber"]),
        Index(value = ["unitId", "measuredAtUtc"]),
    ],
)
data class TelemetryEntity(
    val sessionId: String,
    val unitId: String,
    val signalId: String,
    val sequenceNumber: Long,
    val value: Double?,
    val physicalUnit: String,
    val referenceBasis: String,
    val dryGas: Boolean?,
    val referenceOxygenPercent: Double?,
    val measuredAtUtc: Instant,
    val receivedAtUtc: Instant,
    val quality: String,
    val origin: String,
    val isLate: Boolean,
    val measuredConcentration: Double?,
    val correctedConcentration: Double?,
    val oxygenPercent: Double?,
    val averagingMillis: Long?,
    val completeness: Double?,
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val controlExpected: Double? = null,
    val controlScale: Double? = null,
)

@Entity(
    tableName = "alarms",
    indices = [Index("unitId", "activatedAtUtc"), Index("sessionId", "isActive")],
)
data class AlarmEntity(
    @PrimaryKey val incidentId: String,
    val sessionId: String,
    val unitId: String,
    val ruleVersion: Long?,
    val signalId: String?,
    val reason: String,
    val priority: String,
    val activatedAtUtc: Instant,
    val normalizedAtUtc: Instant? = null,
    val acknowledgedAtUtc: Instant? = null,
    val acknowledgedBy: String? = null,
    val isActive: Boolean = true,
    val isAcknowledged: Boolean = false,
)

@Entity(
    tableName = "dispatch_audit",
    indices = [Index(value = ["idempotencyKey"], unique = true), Index("unitId", "issuedAtUtc")],
)
data class CommandEntity(
    @PrimaryKey val id: String,
    val unitId: String,
    val role: String,
    val author: String,
    val actionType: String,
    val parametersJson: String,
    val expectedStateVersion: Long,
    val idempotencyKey: String,
    val status: String,
    val issuedAtUtc: Instant,
    val resolvedAtUtc: Instant,
    val reason: String?,
    val relatedIncidentId: String?,
    val resultingStateVersion: Long?,
)

@Entity(
    tableName = "simulation_events",
    primaryKeys = ["sessionId", "sequenceNumber"],
    indices = [Index("sessionId", "atUtc")],
)
data class SimulationEventEntity(
    val sessionId: String,
    val sequenceNumber: Long,
    val atUtc: Instant,
    val kind: String,
    val details: String,
    val incidentId: String?,
)

@Entity(tableName = "shift_receipts")
data class ShiftReceiptEntity(
    @PrimaryKey val reportId: String,
    val unitId: String,
    val reportJson: String,
    val status: String,
    val receivedAtUtc: Instant,
)
