package com.example.cw_thermalpowerstation.data.repository

import com.example.cw_thermalpowerstation.data.local.CcgtDatabase
import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity
import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.model.CriticalIncident
import com.example.cw_thermalpowerstation.simulator.model.Alarm
import com.example.cw_thermalpowerstation.simulator.model.Severity
import java.time.Clock
import java.time.Instant

class AlarmRepository(
    private val database: CcgtDatabase,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val dao = database.ccgt()

    fun observeJournal(unitId: String) = dao.observeAlarms(unitId)

    fun observeActive(unitId: String) = dao.observeActiveAlarms(unitId)

    suspend fun incident(id: String) = dao.alarm(id)

    fun observeIncident(id: String) = dao.observeIncident(id)

    suspend fun acknowledge(incidentId: String, author: String): Boolean {
        require(author.isNotBlank())
        return dao.acknowledge(incidentId, author, clock.instant()) == 1
    }

    internal suspend fun recordAlarm(session: SessionEntity, alarm: Alarm): CriticalIncident? {
        val previous = dao.alarm(alarm.incidentId)
        // Replay and severity updates from the simulator preserve the dispatcher acknowledgment.
        val row = AlarmEntity(
            alarm.incidentId, session.id, session.unitId, alarm.ruleVersion, alarm.signal.id,
            alarm.reason, alarm.priority.name, alarm.activatedAt, alarm.normalizedAt,
            previous?.acknowledgedAtUtc ?: alarm.acknowledgedAt,
            previous?.acknowledgedBy ?: alarm.acknowledgedBy,
            alarm.active, previous?.isAcknowledged == true || alarm.acknowledged,
        )
        dao.putAlarm(row)
        return if (row.isActive && row.priority == Severity.C.name &&
            (previous?.priority != Severity.C.name || !previous.isActive)
        ) CriticalIncident(row.incidentId, row.reason, trip = false) else null
    }

    /** Called inside the transaction that commits TRIPPED -> STOPPED. */
    internal suspend fun normalizeTrips(unitId: String, at: Instant) = dao.normalizeTrips(unitId, at)

    internal suspend fun recordTrip(session: SessionEntity, id: String, at: Instant): CriticalIncident? {
        if (dao.alarm(id) != null) return null
        val reason = "Аварійне відключення енергоблока"
        dao.putAlarm(AlarmEntity(id, session.id, session.unitId, null, null, reason, Severity.C.name, at))
        return CriticalIncident(id, reason, trip = true)
    }
}
