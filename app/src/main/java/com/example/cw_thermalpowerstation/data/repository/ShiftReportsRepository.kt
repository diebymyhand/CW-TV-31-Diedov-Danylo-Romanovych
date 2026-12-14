package com.example.cw_thermalpowerstation.data.repository

import androidx.room.withTransaction
import com.example.cw_thermalpowerstation.data.local.CcgtDatabase
import com.example.cw_thermalpowerstation.data.model.ShiftReportDetails
import com.example.cw_thermalpowerstation.data.remote.CcgtApiService
import com.example.cw_thermalpowerstation.data.remote.ErrorHandler
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.physics.ThermalPlantCalculator
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

class ShiftRepository(
    private val database: CcgtDatabase,
    private val service: CcgtApiService,
) {
    private val dao = database.ccgt()

    suspend fun loadSchedule(unitId: String) = ErrorHandler.request { service.loadSchedule(unitId) }
    suspend fun ambient(unitId: String) = ErrorHandler.request { service.ambient(unitId) }
    suspend fun submit(report: ShiftReport) = ErrorHandler.request { service.submitReport(report) }
    suspend fun receipt(reportId: String) = dao.receipt(reportId)

    suspend fun buildReport(
        reportId: String,
        sessionId: String,
        from: Instant,
        to: Instant,
        displayZone: ZoneId,
    ): ShiftReport? = buildReportDetails(reportId, sessionId, from, to, displayZone)?.report

    suspend fun buildReportDetails(
        reportId: String,
        sessionId: String,
        from: Instant,
        to: Instant,
        displayZone: ZoneId,
    ): ShiftReportDetails? {
        require(reportId.isNotBlank() && from < to)
        return database.withTransaction {
            val session = dao.session(sessionId) ?: return@withTransaction null
            val rows = dao.reportMeasurements(sessionId, from.minus(maxGap), to.plus(maxGap))
            val paired = rows.groupBy { it.measuredAtUtc }.mapNotNull { (at, group) ->
                val power = group.lastOrNull { it.signalId == Signal.NET_POWER.id }?.value
                val fuel = group.lastOrNull { it.signalId == Signal.GAS_FLOW.id }?.value
                if (power == null || fuel == null) null else TotalsPoint(at, power, fuel)
            }
            var energyMwh = 0.0
            var fuelKg = 0.0
            var coveredSeconds = 0.0
            for ((left, right) in paired.zipWithNext()) {
                val span = Duration.between(left.at, right.at)
                if (span > maxGap) continue
                val start = maxOf(from, left.at)
                val end = minOf(to, right.at)
                if (start >= end) continue
                val seconds = Duration.between(start, end).fractionalSeconds()
                val first = Duration.between(left.at, start).fractionalSeconds() / span.fractionalSeconds()
                val last = Duration.between(left.at, end).fractionalSeconds() / span.fractionalSeconds()
                val midpoint = (first + last) / 2.0
                energyMwh += (left.mw + (right.mw - left.mw) * midpoint) * seconds / 3600.0
                fuelKg += (left.kgPerHour + (right.kgPerHour - left.kgPerHour) * midpoint) * seconds / 3600.0
                coveredSeconds += seconds
            }
            val fuelMwh = fuelKg * ThermalPlantCalculator.netlFuelLhvMjPerKg / 3600.0
            val efficiency = fuelMwh.takeIf { it > 0 }?.let { energyMwh / it * 100.0 }
            val events = dao.events(sessionId, from, to)
            val ids = events.map { it.incidentId ?: "${it.sessionId}:${it.sequenceNumber}" }.distinct()
            val report = ShiftReport(
                reportId, session.unitId, session.id, from.toString(), to.toString(), displayZone.id,
                energyMwh, fuelKg, efficiency, coveredSeconds / Duration.between(from, to).fractionalSeconds(),
                ids, simulated = true,
            )
            ShiftReportDetails(report, events)
        }
    }

    private data class TotalsPoint(val at: Instant, val mw: Double, val kgPerHour: Double)

    private companion object {
        val maxGap: Duration = Duration.ofSeconds(1)
    }
}

private fun Duration.fractionalSeconds() = seconds + nano / 1_000_000_000.0
