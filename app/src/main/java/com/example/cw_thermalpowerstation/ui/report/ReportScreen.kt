package com.example.cw_thermalpowerstation.ui.report

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.cw_thermalpowerstation.data.model.eventTitle
import com.example.cw_thermalpowerstation.data.model.formatted
import com.example.cw_thermalpowerstation.data.model.localText
import com.example.cw_thermalpowerstation.export.ReportExporter
import com.example.cw_thermalpowerstation.export.ReportFormat
import com.example.cw_thermalpowerstation.ui.components.Metric
import com.example.cw_thermalpowerstation.ui.components.StationCard
import com.example.cw_thermalpowerstation.ui.components.StationPage
import com.example.cw_thermalpowerstation.ui.components.StatusText

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportScreen(state: ReportUiState, model: ReportViewModel, openIncident: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ReportFormat.CSV.mime)) { uri ->
        if (uri == null) model.finishExport(null)
        else model.finishExport { format, details -> ReportExporter.write(context, uri, format, details) }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ReportFormat.PDF.mime)) { uri ->
        if (uri == null) model.finishExport(null)
        else model.finishExport { format, details -> ReportExporter.write(context, uri, format, details) }
    }

    StationPage {
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        StationCard("Інтервал зміни") {
            if (!state.loading && state.sessions.isEmpty()) Text("Звіт доступний після запуску сесії.")
            if (state.sessions.isNotEmpty()) {
                SessionPicker(state, model::selectSession)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(model::useSessionInterval, enabled = !state.busy) { Text("За сесію") }
                    OutlinedButton({ model.useLastMinutes(15) }, enabled = !state.busy) { Text("Останні 15 хв") }
                }
                OutlinedTextField(state.from, model::setFrom, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Початок · UTC") }, enabled = !state.busy)
                OutlinedTextField(state.to, model::setTo, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Кінець · UTC") }, enabled = !state.busy)
                Button(model::generate, enabled = !state.busy && state.sessionId != null) { Text("Сформувати звіт") }
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { StatusText(it, MaterialTheme.colorScheme.error) }
        }

        state.details?.let { details ->
            val report = details.report
            StationCard("Показники зміни") {
                Text("СИМУЛЯЦІЯ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Metric("Енергія нетто", report.energyMwh.formatted(3), "МВт·год")
                Metric("Витрачене паливо", report.fuelKg.formatted(2), "кг")
                Metric("ККД зміни за LHV",
                    report.netLhvEfficiencyPercent?.formatted(2) ?: "Не застосовується",
                    if (report.netLhvEfficiencyPercent == null) "" else "%")
                Metric("Повнота даних", (report.completeness * 100).formatted(1), "%")
                if (report.completeness < 1) StatusText("У вибраному інтервалі є прогалини телеметрії.")
                Text("Часовий пояс звіту · ${report.displayTimeZone}", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(model::send, enabled = !state.busy && state.receipt == null) { Text("Надіслати звіт") }
                    OutlinedButton({ model.prepareExport(ReportFormat.CSV)?.let(csv::launch) },
                        enabled = !state.busy) { Text("Експорт CSV") }
                    OutlinedButton({ model.prepareExport(ReportFormat.PDF)?.let(pdf::launch) },
                        enabled = !state.busy) { Text("Експорт PDF") }
                }
                state.receipt?.let { receipt ->
                    StatusText(if (receipt.status == "ACCEPTED_LOCALLY") "Прийнято локально" else receipt.status)
                    Text("ID квитанції · ${receipt.reportId}", style = MaterialTheme.typography.bodySmall)
                }
                state.message?.let { StatusText(it) }
            }
            StationCard("Події зміни") {
                if (details.events.isEmpty()) Text("У вибраному інтервалі подій немає.")
                details.events.forEach { event ->
                    Text(event.eventTitle(), style = MaterialTheme.typography.labelLarge)
                    Text(event.atUtc.localText(), style = MaterialTheme.typography.bodySmall)
                    event.incidentId?.let { id -> TextButton({ openIncident(id) }) { Text("Відкрити інцидент") } }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun SessionPicker(state: ReportUiState, select: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selected = state.sessions.firstOrNull { it.id == state.sessionId }
    Box {
        OutlinedButton({ expanded = true }, enabled = !state.busy) {
            Text(selected?.let { "Сесія від ${it.startedAtUtc.localText()}" } ?: "Вибрати сесію")
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            state.sessions.forEach { session ->
                DropdownMenuItem(text = { Text(session.startedAtUtc.localText()) }, onClick = {
                    expanded = false
                    select(session.id)
                })
            }
        }
    }
}
