package com.example.cw_thermalpowerstation.data.remote.dto

data class LoadPoint(val atUtc: String, val targetMw: Double)

data class LoadSchedule(val unitId: String, val sessionId: String, val points: List<LoadPoint>, val simulated: Boolean)

data class AmbientConditions(
    val unitId: String,
    val sessionId: String,
    val measuredAtUtc: String,
    val temperatureC: Double,
    val pressureKpa: Double,
    val simulated: Boolean,
)

data class ShiftReport(
    val reportId: String,
    val unitId: String,
    val sessionId: String,
    val fromUtc: String,
    val toUtc: String,
    val displayTimeZone: String,
    val energyMwh: Double,
    val fuelKg: Double,
    val netLhvEfficiencyPercent: Double?,
    val completeness: Double,
    val eventIds: List<String>,
    val simulated: Boolean,
)

data class ShiftReceipt(val reportId: String, val status: String, val receivedAtUtc: String)
