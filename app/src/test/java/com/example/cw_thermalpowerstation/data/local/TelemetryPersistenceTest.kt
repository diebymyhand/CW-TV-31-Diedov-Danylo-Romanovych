package com.example.cw_thermalpowerstation.data.local

import android.app.Application
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.Signal
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TelemetryPersistenceTest : RoomRepositoryTestFixture() {
    @Test
    fun telemetryPublishesHistoryDeduplicatesAndAgesWithoutNewSamples() = runBlocking {
        val session = startSession()
        val times = MutableStateFlow(epoch.plusSeconds(2))
        val current = telemetry.observeCurrent(session, times = times).produceIn(this)
        val history = telemetry.observeHistory(session, Signal.NET_POWER).produceIn(this)
        try {
            assertTrue(withTimeout(10_000) { history.receive() }.isEmpty())
            assertEquals(MeasurementQuality.MISSING,
                withTimeout(10_000) { current.receive() }.getValue(Signal.NET_POWER).quality)
            assertTrue(telemetry.record(sample(session, Signal.NET_POWER, 2, 2, 640.0)))
            assertEquals(640.0, withTimeout(10_000) { history.receive() }.single().value!!, 0.0)
            assertEquals(2L, withTimeout(10_000) { current.receive() }
                .getValue(Signal.NET_POWER).lastValidMeasurement!!.sequenceNumber)

            assertTrue(telemetry.record(sample(session, Signal.NET_POWER, 1, 1, 630.0)))
            assertFalse(telemetry.record(sample(session, Signal.NET_POWER, 2, 3, 500.0)))
            assertTrue(telemetry.record(sample(session, Signal.NET_POWER, 3, 4, Double.NaN)))
            val archived = telemetry.observeHistory(session, Signal.NET_POWER).first()
            assertEquals(listOf(1L, 2L, 3L), archived.map { it.sequenceNumber })
            assertTrue(archived.first().isLate)
            assertEquals(MeasurementQuality.INVALID.name, archived.last().quality)
            times.value = epoch.plusSeconds(6)
            val stale = withTimeout(10_000) {
                var reading = current.receive().getValue(Signal.NET_POWER)
                while (!reading.isStale || reading.latestMeasurement?.quality != MeasurementQuality.INVALID.name) {
                    reading = current.receive().getValue(Signal.NET_POWER)
                }
                reading
            }
            assertEquals(MeasurementQuality.STALE, stale.quality)
            assertEquals(MeasurementQuality.INVALID.name, stale.latestMeasurement!!.quality)
            assertEquals(640.0, stale.lastValidMeasurement!!.value!!, 0.0)
        } finally {
            current.cancel()
            history.cancel()
        }
    }
}
