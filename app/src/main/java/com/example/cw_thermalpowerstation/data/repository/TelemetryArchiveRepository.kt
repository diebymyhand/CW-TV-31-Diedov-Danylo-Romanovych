package com.example.cw_thermalpowerstation.data.repository

import androidx.room.withTransaction
import com.example.cw_thermalpowerstation.data.local.CcgtDatabase
import com.example.cw_thermalpowerstation.data.local.entity.PowerUnitEntity
import com.example.cw_thermalpowerstation.data.local.entity.StoredSessionStatus
import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity
import com.example.cw_thermalpowerstation.data.model.IncidentNotifier
import com.example.cw_thermalpowerstation.data.model.SignalReading
import com.example.cw_thermalpowerstation.data.model.toEntity
import com.example.cw_thermalpowerstation.simulator.model.Measurement
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationEvent
import com.example.cw_thermalpowerstation.simulator.model.SimulationRecord
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

private val standardMaxAge = Duration.ofSeconds(3)

class TelemetryRepository(
    private val database: CcgtDatabase,
    private val alarms: AlarmRepository,
    private val notifier: IncidentNotifier = IncidentNotifier {},
    private val clock: Clock = Clock.systemUTC(),
) {
    private val dao = database.ccgt()

    fun observeHistory(sessionId: String, signal: Signal) = dao.observeHistory(sessionId, signal.id)

    fun observeRecentHistory(sessionId: String, signal: Signal) = dao.observeRecentHistory(sessionId, signal.id)

    fun observeCurrent(
        sessionId: String,
        maxAgeFor: (Signal) -> Duration = { standardMaxAge },
        times: Flow<Instant> = ticks(),
    ): Flow<Map<Signal, SignalReading>> = combine(dao.observeLatestReadings(sessionId), times) { rows, now ->
        val bySignal = rows.groupBy { it.signalId }
        Signal.entries.associateWith { signal ->
            val readings = bySignal[signal.id].orEmpty()
            val latest = readings.firstOrNull()
            val lastValid = readings.firstOrNull { it.quality == MeasurementQuality.GOOD.name && !it.isLate }
            val isStale = lastValid != null && Duration.between(lastValid.measuredAtUtc, now) > maxAgeFor(signal)
            val quality = if (isStale) MeasurementQuality.STALE
                else latest?.let { MeasurementQuality.valueOf(it.quality) } ?: MeasurementQuality.MISSING
            SignalReading(lastValid, quality, latest, isStale)
        }
    }.distinctUntilChanged()

    suspend fun record(measurement: Measurement): Boolean =
        database.withTransaction { saveMeasurement(measurement) }

    suspend fun archive(records: List<SimulationRecord>) {
        val notifications = database.withTransaction {
            records.mapNotNull { record ->
                val session = checkNotNull(dao.session(record.sessionId))
                val event = record.event
                if (event is SimulationEvent.Sample) {
                    require(event.measurement.sessionId == session.id && event.measurement.unitId == session.unitId)
                    saveMeasurement(event.measurement)
                    return@mapNotNull null
                }
                if (dao.insertEvent(record.toEntity()) == -1L) return@mapNotNull null
                when (event) {
                    is SimulationEvent.UnitChanged -> {
                        val previous = dao.unit(session.unitId)
                        require(event.unit.id == session.unitId)
                        if (previous != null && event.unit.stateVersion > previous.stateVersion &&
                            session.status == StoredSessionStatus.ACTIVE
                        ) {
                            dao.putUnit(PowerUnitEntity.from(event.unit))
                            if (previous.mode == OperatingMode.TRIPPED.name &&
                                event.unit.mode == OperatingMode.STOPPED
                            ) alarms.normalizeTrips(session.unitId, record.at)
                        }
                        null
                    }
                    is SimulationEvent.AlarmChanged -> alarms.recordAlarm(session, event.alarm)
                    is SimulationEvent.Trip -> alarms.recordTrip(session, event.incidentId, record.at)
                    SimulationEvent.SessionInterrupted, SimulationEvent.SessionCompleted -> {
                        if (session.status == StoredSessionStatus.ACTIVE) {
                            val status = if (event == SimulationEvent.SessionCompleted) StoredSessionStatus.COMPLETED
                                else StoredSessionStatus.INTERRUPTED
                            dao.updateSession(session.copy(status = status, endedAtUtc = record.at))
                        }
                        null
                    }
                    is SimulationEvent.TelemetryGap, is SimulationEvent.CorrelatedDeviation -> null
                    is SimulationEvent.Sample -> error("Samples are written to the telemetry table")
                }
            }
        }
        notifications.forEach(notifier::publish)
    }

    private suspend fun saveMeasurement(sample: Measurement): Boolean {
        val session = checkNotNull(dao.session(sample.sessionId))
        require(session.unitId == sample.unitId)
        val previous = dao.newestMeasurement(sample.sessionId, sample.signal.id)
        val late = previous != null &&
            (sample.measuredAt < previous.measuredAtUtc ||
                sample.measuredAt == previous.measuredAtUtc && sample.sequence < previous.sequenceNumber)
        val emission = sample.emission
        val row = TelemetryEntity(
            sample.sessionId, sample.unitId, sample.signal.id, sample.sequence,
            sample.value?.takeIf(Double::isFinite), sample.physicalUnit.symbol,
            sample.basis.description, sample.basis.dryGas, sample.basis.referenceOxygenPercent,
            sample.measuredAt, sample.receivedAt,
            sample.qualityAt(sample.receivedAt, standardMaxAge).name, sample.origin.name,
            late, emission?.measuredConcentration, emission?.correctedConcentration,
            emission?.oxygenPercent, emission?.averagingPeriod?.toMillis(), emission?.completeness,
            controlExpected = sample.controlProfile?.expected, controlScale = sample.controlProfile?.scale,
        )
        return dao.insertMeasurement(row) != -1L
    }

    private fun ticks(): Flow<Instant> = flow {
        while (true) {
            emit(clock.instant())
            delay(1_000)
        }
    }
}
