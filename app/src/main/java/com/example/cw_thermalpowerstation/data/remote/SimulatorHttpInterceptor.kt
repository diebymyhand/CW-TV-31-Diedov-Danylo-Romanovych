package com.example.cw_thermalpowerstation.data.remote

import com.example.cw_thermalpowerstation.data.model.LocalSimulatorSource
import com.example.cw_thermalpowerstation.data.model.ReceiptSubmission
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

/** Application interceptor. Every request ends in a local HTTP response. */
class LocalSimulatorInterceptor(
    private val source: LocalSimulatorSource,
    private val gson: Gson = Gson(),
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val segments = request.url.pathSegments
        val reply = try {
            when {
                request.method == "GET" && segments.size == 3 && segments[0] == "units" &&
                    segments[2] in setOf("load-schedule", "ambient") -> {
                    val snapshot = runBlocking { source.snapshot(segments[1]) }
                    when {
                        snapshot == null -> Reply(404, "Unknown unit or session")
                        segments[2] == "ambient" -> Reply(200, "OK", snapshot.ambient)
                        else -> Reply(200, "OK", snapshot.loadSchedule)
                    }
                }
                request.method == "POST" && segments == listOf("shift-reports") -> {
                    val buffer = Buffer()
                    request.body?.writeTo(buffer)
                    val report = parseReport(buffer.readUtf8())
                    if (report == null) Reply(400, "Invalid shift report")
                    else when (val receipt = runBlocking { source.accept(report) }) {
                        is ReceiptSubmission.Accepted -> Reply(200, "OK", receipt.receipt)
                        ReceiptSubmission.UnknownSession -> Reply(404, "Unknown unit or session")
                        ReceiptSubmission.Conflict -> Reply(409, "Report ID already used")
                    }
                }
                else -> Reply(404, "Unknown route")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            Reply(500, "Local data unavailable")
        }
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(reply.code)
            .message(reply.message)
            .body(gson.toJson(reply.body).toResponseBody(JSON))
            .build()
    }

    private fun parseReport(json: String): ShiftReport? = try {
        val fields = gson.fromJson(json, JsonObject::class.java)
        fields?.takeIf { REQUIRED_FIELDS.all { key -> it.has(key) && !it.get(key).isJsonNull } }
            ?.let { gson.fromJson(it, ShiftReport::class.java) }
            ?.takeIf { report ->
                report.reportId.isNotBlank() && report.unitId.isNotBlank() && report.sessionId.isNotBlank() &&
                    Instant.parse(report.fromUtc) < Instant.parse(report.toUtc) &&
                    ZoneId.of(report.displayTimeZone).id.isNotBlank() &&
                    report.energyMwh.isFinite() && report.energyMwh >= 0.0 &&
                    report.fuelKg.isFinite() && report.fuelKg >= 0.0 &&
                    report.completeness in 0.0..1.0 &&
                    (report.netLhvEfficiencyPercent == null || report.netLhvEfficiencyPercent in 0.0..100.0) &&
                    report.eventIds.none { it.isBlank() } && report.simulated
            }
    } catch (_: RuntimeException) {
        null
    }

    private data class Reply(
        val code: Int,
        val message: String,
        val body: Any = mapOf("message" to message),
    )

    private companion object {
        val JSON = "application/json".toMediaType()
        val REQUIRED_FIELDS = listOf("energyMwh", "fuelKg", "completeness", "simulated")
    }
}
