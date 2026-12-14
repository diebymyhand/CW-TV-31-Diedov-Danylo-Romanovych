package com.example.cw_thermalpowerstation.data.local

import androidx.room.withTransaction
import com.example.cw_thermalpowerstation.data.local.entity.ShiftReceiptEntity
import com.example.cw_thermalpowerstation.data.model.LocalSimulatorSnapshot
import com.example.cw_thermalpowerstation.data.model.LocalSimulatorSource
import com.example.cw_thermalpowerstation.data.model.ReceiptSubmission
import com.example.cw_thermalpowerstation.data.remote.dto.AmbientConditions
import com.example.cw_thermalpowerstation.data.remote.dto.LoadPoint
import com.example.cw_thermalpowerstation.data.remote.dto.LoadSchedule
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReceipt
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport
import com.google.gson.Gson
import java.time.Clock
import java.time.temporal.ChronoUnit

class RoomSimulatorSource(
    private val database: CcgtDatabase,
    private val clock: Clock = Clock.systemUTC(),
    private val gson: Gson = Gson(),
) : LocalSimulatorSource {
    private val dao = database.ccgt()

    override suspend fun snapshot(unitId: String): LocalSimulatorSnapshot? = database.withTransaction {
        val session = dao.latestSession(unitId) ?: return@withTransaction null
        val loads = gson.fromJson(session.plannedLoadsJson, Array<LoadPoint>::class.java).toList()
        val at = session.endedAtUtc ?: clock.instant()
        LocalSimulatorSnapshot(
            LoadSchedule(unitId, session.id, loads, simulated = true),
            AmbientConditions(unitId, session.id, at.toString(),
                session.ambientTemperatureC, session.ambientPressureKpa, simulated = true),
        )
    }

    override suspend fun accept(report: ShiftReport): ReceiptSubmission = database.withTransaction {
        val session = dao.session(report.sessionId)
        if (session?.unitId != report.unitId) return@withTransaction ReceiptSubmission.UnknownSession
        val json = gson.toJson(report)
        val previous = dao.receipt(report.reportId)
        if (previous != null && previous.reportJson != json) return@withTransaction ReceiptSubmission.Conflict
        val receipt = previous ?: ShiftReceiptEntity(
            report.reportId, report.unitId, json, "ACCEPTED_LOCALLY", clock.instant().truncatedTo(ChronoUnit.MILLIS),
        ).also { dao.insertReceipt(it) }
        ReceiptSubmission.Accepted(ShiftReceipt(receipt.reportId, receipt.status, receipt.receivedAtUtc.toString()))
    }
}
