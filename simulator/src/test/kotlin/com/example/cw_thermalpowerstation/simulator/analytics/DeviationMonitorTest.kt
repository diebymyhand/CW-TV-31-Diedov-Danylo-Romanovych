package com.example.cw_thermalpowerstation.simulator.analytics

import com.example.cw_thermalpowerstation.simulator.model.Alarm
import com.example.cw_thermalpowerstation.simulator.model.ControlProfile
import com.example.cw_thermalpowerstation.simulator.model.DeviationAssessment
import com.example.cw_thermalpowerstation.simulator.model.EmissionSample
import com.example.cw_thermalpowerstation.simulator.model.Measurement
import com.example.cw_thermalpowerstation.simulator.model.MeasurementOrigin
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.Severity
import com.example.cw_thermalpowerstation.simulator.model.Signal
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviationMonitorTest {
    private val signal = Signal.NET_POWER
    private val monitor = DeviationMonitor()
    private val profile = ControlProfile(signal, OperatingMode.ON_LOAD, "test", 1, 649.0, 5.0)
    private val epoch = Instant.EPOCH

    @Test
    fun `thresholds are inclusive and transitions use dwell and hysteresis`() {
        assertEquals(Severity.N, sample(0, 639.0).severity)
        assertEquals(Severity.N, sample(1, 669.0).severity)
        assertEquals(Severity.W, sample(3, 669.0).severity)
        assertEquals(Severity.W, sample(4, 670.0).severity)
        assertEquals(Severity.C, sample(6, 670.0).severity)
        assertEquals(Severity.C, sample(7, 667.0).severity)
        assertEquals(Severity.C, sample(9, 667.0).severity)
        assertEquals(Severity.C, sample(10, 665.0).severity)
        assertEquals(Severity.W, sample(12, 665.0).severity)
        assertEquals(Severity.W, sample(13, 657.0).severity)
        assertEquals(Severity.W, sample(15, 657.0).severity)
        assertEquals(Severity.W, sample(16, 656.0).severity)
        assertEquals(Severity.N, sample(18, 656.0).severity)
    }

    @Test
    fun `invalid samples and duplicates cannot normalize an active alarm`() {
        sample(0, 675.0)
        assertEquals(Severity.C, sample(2, 675.0).severity)
        sample(3, 649.0)
        assertEquals(Severity.C, sample(4, 649.0, MeasurementQuality.SUSPECT).severity)
        assertEquals(Severity.C, sample(5, Double.NaN).severity)
        assertEquals(Severity.C, sample(6, null).severity)
        assertEquals(Severity.C, sample(7, 649.0).severity)
        val duplicate = monitor.assess(point(7, 649.0), profile, epoch.plusSeconds(9))
        assertFalse(duplicate.transitioned)
        assertEquals(Severity.C, duplicate.severity)
        assertEquals(Severity.N, sample(9, 649.0).severity)
    }

    @Test
    fun `quality ages from measurement time while severity remains active`() {
        sample(0, 675.0)
        sample(2, 675.0)
        assertEquals(MeasurementQuality.GOOD, monitor.assess(null, profile, epoch.plusSeconds(5)).quality)
        val aged = monitor.assess(null, profile, epoch.plusSeconds(6))
        assertEquals(MeasurementQuality.STALE, aged.quality)
        assertEquals(Severity.C, aged.severity)
        assertNull(aged.deviation)
    }

    @Test
    fun `daily NOx profile requires a complete daily aggregate`() {
        val nox = Signal.NOX
        val daily = ControlProfile.demonstrationDailyNox()
        fun read(sequence: Long, value: Double, period: Duration, completeness: Double): DeviationAssessment {
            val at = epoch.plusSeconds(sequence)
            val point = point(sequence, value).copy(
                signal = nox, physicalUnit = nox.unit, basis = nox.basis,
                emission = EmissionSample(value, value, 15.0, period, completeness),
            )
            return monitor.assess(point, daily, at)
        }
        assertEquals(MeasurementQuality.INVALID, read(0, 60.0, Duration.ofSeconds(1), 1.0).quality)
        assertEquals(Severity.N, read(1, 32.0, Duration.ofDays(1), 1.0).severity)
        assertEquals(Severity.W, read(2, 40.0, Duration.ofDays(1), 1.0).severity)
        assertEquals(Severity.C, read(3, 41.0, Duration.ofDays(1), 1.0).severity)
        assertEquals(Severity.C, read(4, 20.0, Duration.ofDays(1), 0.9).severity)
    }

    @Test
    fun `acknowledgment is independent of alarm activity`() {
        val alarm = Alarm("incident", 1, signal, "test", Severity.C, epoch)
        val acknowledged = alarm.acknowledge("operator", epoch.plusSeconds(1))
        assertTrue(acknowledged.active)
        assertTrue(acknowledged.acknowledged)
        assertEquals("operator", acknowledged.acknowledgedBy)
        assertEquals(acknowledged, acknowledged.acknowledge("other", epoch.plusSeconds(2)))
        assertTrue(acknowledged.copy(active = false).acknowledged)
    }

    private fun sample(second: Long, value: Double?, quality: MeasurementQuality = MeasurementQuality.GOOD) =
        monitor.assess(point(second, value).copy(quality = quality), profile, epoch.plusSeconds(second))

    private fun point(second: Long, value: Double?): Measurement {
        val at = epoch.plusSeconds(second)
        return Measurement("session", "unit", signal, value, signal.unit, signal.basis, at, at,
            MeasurementQuality.GOOD, MeasurementOrigin.SIMULATED, second)
    }
}
