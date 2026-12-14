package com.example.cw_thermalpowerstation.data.remote

import com.example.cw_thermalpowerstation.data.model.LocalSimulatorSnapshot
import com.example.cw_thermalpowerstation.data.model.LocalSimulatorSource
import com.example.cw_thermalpowerstation.data.model.ReceiptSubmission
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport
import com.google.gson.JsonParser
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class CcgtApiServiceTest {
    @Test
    fun retrofitUsesExpectedPathsMethodsAndPostBody() = runTest {
        MockWebServer().use { server ->
            val api = CcgtApiService.create(server.url("/").toString())
            server.enqueue(json("""{"unitId":"u","sessionId":"s","points":[{"atUtc":"2026-12-09T06:00:00Z","targetMw":649}],"simulated":true}"""))
            assertEquals(649.0, api.loadSchedule("u").points.single().targetMw, 0.0)
            assertEquals("GET", server.takeRequest().also { assertEquals("/units/u/load-schedule", it.path) }.method)

            server.enqueue(json("""{"unitId":"u","sessionId":"s","measuredAtUtc":"2026-12-09T06:00:00Z","temperatureC":15,"pressureKpa":101.3,"simulated":true}"""))
            assertEquals(15.0, api.ambient("u").temperatureC, 0.0)
            assertEquals("GET", server.takeRequest().also { assertEquals("/units/u/ambient", it.path) }.method)

            server.enqueue(json("""{"reportId":"shift","status":"ACCEPTED_LOCALLY","receivedAtUtc":"2026-12-09T06:01:00Z"}"""))
            assertEquals("shift", api.submitReport(report()).reportId)
            val submitted = server.takeRequest()
            assertEquals("/shift-reports", submitted.path)
            assertEquals("POST", submitted.method)
            assertTrue(submitted.getHeader("Content-Type")!!.startsWith("application/json"))
            val p = JsonParser.parseString(submitted.body.readUtf8()).asJsonObject
            assertEquals("shift", p.get("reportId").asString)
            assertEquals(25.0, p.get("energyMwh").asDouble, 0.0)
            assertEquals("s", p.get("sessionId").asString)
            assertEquals("UTC", p.get("displayTimeZone").asString)
            assertTrue(p.get("simulated").asBoolean)
        }
    }

    @Test
    fun wrapsHttpJsonAndConnectionFailuresAsTypedResults() = runTest {
        MockWebServer().use { server ->
            val api = CcgtApiService.create(server.url("/").toString())
            server.enqueue(MockResponse().setResponseCode(404))
            assertEquals(ApiResult.Failure(ApiFailure.Http(404, ApiFailure.HttpKind.NOT_FOUND, false)),
                ErrorHandler.request { api.loadSchedule("u") })
            server.enqueue(MockResponse().setResponseCode(503))
            assertEquals(ApiResult.Failure(ApiFailure.Http(503, ApiFailure.HttpKind.SERVER, true)),
                ErrorHandler.request { api.loadSchedule("u") })
            server.enqueue(json("""{"points":[invalid]}"""))
            assertEquals(ApiResult.Failure(ApiFailure.InvalidJson),
                ErrorHandler.request { api.loadSchedule("u") })
        }

        // A closed listener produces a connection failure before any HTTP or JSON body.
        val closedServerUrl = MockWebServer().use { it.url("/").toString() }
        val disconnected = CcgtApiService.create(closedServerUrl)
        assertEquals(ApiResult.Failure(ApiFailure.Connection),
            ErrorHandler.request { disconnected.loadSchedule("u") })
        assertEquals(ApiFailure.Timeout, ErrorHandler.classify(SocketTimeoutException()))
        assertThrows(CancellationException::class.java) { ErrorHandler.classify(CancellationException()) }
    }

    @Test
    fun localInterceptorReturns404WithoutNetworkFallback() {
        val source = object : LocalSimulatorSource {
            override suspend fun snapshot(unitId: String): LocalSimulatorSnapshot? = error("Unknown route reached data")
            override suspend fun accept(report: ShiftReport): ReceiptSubmission = error("Unknown route reached data")
        }
        val client = OkHttpClient.Builder().addInterceptor(LocalSimulatorInterceptor(source)).build()
        client.newCall(Request.Builder().url("https://ccgt.invalid/unknown").build()).execute().use { response ->
            assertEquals(404, response.code)
        }
    }

    private fun json(body: String) = MockResponse().addHeader("Content-Type", "application/json").setBody(body)

    private fun report() = ShiftReport(
        "shift", "u", "s", "2026-12-09T06:00:00Z", "2026-12-09T06:01:00Z", "UTC",
        25.0, 100.0, 50.0, 0.85, listOf("event"), simulated = true,
    )
}
