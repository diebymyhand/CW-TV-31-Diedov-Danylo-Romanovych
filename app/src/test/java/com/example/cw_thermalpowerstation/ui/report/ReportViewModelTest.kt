package com.example.cw_thermalpowerstation.ui.report

import com.example.cw_thermalpowerstation.export.ReportExporter
import com.example.cw_thermalpowerstation.export.ReportFormat
import com.example.cw_thermalpowerstation.ui.testing.ConsoleViewModelTestFixture
import java.io.ByteArrayOutputStream
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModelTest : ConsoleViewModelTestFixture() {
    @Test
    fun reportUsesSelectedIntervalAndEmitsLocallyAcceptedReceipt() = runTest(dispatcher) {
        data.sessions.value = listOf(data.session)
        val model = ReportViewModel(data, clock, ZoneOffset.UTC).also(models::add)
        assertTrue(model.state.value.loading)
        runCurrent()
        model.setFrom(at.plusSeconds(10).toString())
        model.setTo(at.plusSeconds(90).toString())
        model.generate()
        runCurrent()
        val report = model.state.value.details!!.report
        assertEquals(at.plusSeconds(10).toString(), report.fromUtc)
        assertEquals(at.plusSeconds(90).toString(), report.toUtc)
        assertEquals(0.80, report.completeness, 0.0)
        model.send()
        runCurrent()
        assertEquals(report, data.sent.single())
        assertEquals("ACCEPTED_LOCALLY", model.state.value.receipt!!.status)
        assertEquals(report.reportId, model.state.value.receipt!!.reportId)

        assertNotNull(model.prepareExport(ReportFormat.CSV))
        model.finishExport { format, details ->
            assertEquals(ReportFormat.CSV, format)
            val output = ByteArrayOutputStream()
            ReportExporter.csv(output, details)
            val csv = output.toString(Charsets.UTF_8)
            assertTrue(csv.contains("СИМУЛЯЦІЯ"))
            assertTrue(csv.contains(report.fromUtc))
            assertTrue(csv.contains("МВт·год"))
        }
        runCurrent()
        assertEquals("Файл CSV збережено.", model.state.value.message)
    }
}
