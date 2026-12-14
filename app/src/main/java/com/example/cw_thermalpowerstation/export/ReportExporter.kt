package com.example.cw_thermalpowerstation.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.cw_thermalpowerstation.data.model.ShiftReportDetails
import com.example.cw_thermalpowerstation.data.model.eventTitle
import com.example.cw_thermalpowerstation.data.model.formatted
import com.example.cw_thermalpowerstation.data.model.localText
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object ReportExporter {
    suspend fun write(context: Context, uri: Uri, format: ReportFormat, details: ShiftReportDetails) =
        withContext(Dispatchers.IO) {
            val output = checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
            output.use {
                when (format) {
                    ReportFormat.CSV -> csv(it, details)
                    ReportFormat.PDF -> pdf(it, details)
                }
            }
        }

    internal fun csv(output: OutputStream, details: ShiftReportDetails) {
        val writer = output.bufferedWriter(Charsets.UTF_8)
        writer.write("\uFEFF")
        fun row(vararg cells: String) {
            writer.write(cells.joinToString(",") { cell -> "\"" + cell.replace("\"", "\"\"") + "\"" })
            writer.write("\r\n")
        }
        val report = details.report
        row("СИМУЛЯЦІЯ", "Звіт зміни ПГУ")
        row("ID звіту", report.reportId)
        row("Енергоблок", report.unitId)
        row("Сесія", report.sessionId)
        row("Початок UTC", report.fromUtc)
        row("Кінець UTC", report.toUtc)
        row("Часовий пояс", report.displayTimeZone)
        row("Енергія нетто, МВт·год", report.energyMwh.toString())
        row("Паливо, кг", report.fuelKg.toString())
        row("ККД нетто за LHV, %", report.netLhvEfficiencyPercent?.toString() ?: "Не застосовується")
        row("Повнота даних, %", (report.completeness * 100).toString())
        row("Прогалини", if (report.completeness < 1) "Є" else "Не виявлено")
        row("Час події UTC", "Подія", "ID інциденту")
        details.events.forEach { row(it.atUtc.toString(), it.eventTitle(), it.incidentId.orEmpty()) }
        writer.flush()
    }

    internal fun pdf(output: OutputStream, details: ShiftReportDetails) {
        val report = details.report
        val zone = ZoneId.of(report.displayTimeZone)
        val lines = buildList {
            add("Блок ${report.unitId}  •  Сесія ${report.sessionId}")
            add("ID звіту ${report.reportId}")
            add("Початок UTC  ${report.fromUtc}")
            add("Кінець UTC  ${report.toUtc}")
            add("Місцевий інтервал (${zone.id})")
            add("${Instant.parse(report.fromUtc).localText(zone)} — ${Instant.parse(report.toUtc).localText(zone)}")
            add("")
            add("Енергія нетто  ${report.energyMwh.formatted(3)} МВт·год")
            add("Паливо  ${report.fuelKg.formatted(2)} кг")
            add("ККД нетто за LHV  ${report.netLhvEfficiencyPercent?.let { "${it.formatted(2)} %" } ?: "Не застосовується"}")
            add("Повнота даних  ${(report.completeness * 100).formatted(1)} %")
            add(if (report.completeness < 1) "В інтервалі є прогалини телеметрії." else "Прогалин не виявлено.")
            add("")
            add("Події (UTC)")
            if (details.events.isEmpty()) add("У вибраному інтервалі подій немає.")
            details.events.forEach { event ->
                add("${event.atUtc}  ${event.eventTitle()}")
                event.incidentId?.let { add("Інцидент  $it") }
            }
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textSize = 12f
        }
        val wrapped = lines.flatMap { wrap(it, paint) }
        val document = PdfDocument()
        try {
            wrapped.chunked(35).forEachIndexed { index, content ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
                try {
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    paint.color = Color.rgb(141, 66, 27)
                    paint.textSize = 12f
                    canvas.drawText("СИМУЛЯЦІЯ", 42f, 46f, paint)
                    paint.textSize = 24f
                    canvas.drawText("Звіт зміни ПГУ", 42f, 79f, paint)
                    paint.textSize = 12f
                    paint.color = Color.rgb(36, 40, 45)
                    content.forEachIndexed { row, line -> canvas.drawText(line, 42f, 112f + row * 18f, paint) }
                    canvas.drawText("Сторінка ${index + 1}", 42f, 795f, paint)
                } finally {
                    document.finishPage(page)
                }
            }
            document.writeTo(output)
        } finally {
            document.close()
        }
    }

    private fun wrap(line: String, paint: Paint): List<String> {
        if (line.isEmpty()) return listOf("")
        return buildList {
            var rest = line
            while (rest.isNotEmpty()) {
                val limit = paint.breakText(rest, true, 510f, null).coerceAtLeast(1)
                val space = if (limit < rest.length) rest.lastIndexOf(' ', limit) else -1
                val split = if (space > 0) space else limit
                add(rest.take(split).trimEnd())
                rest = rest.drop(split).trimStart()
            }
        }
    }
}
