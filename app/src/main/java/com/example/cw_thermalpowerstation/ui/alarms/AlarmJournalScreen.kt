package com.example.cw_thermalpowerstation.ui.alarms

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity
import com.example.cw_thermalpowerstation.data.model.localText
import com.example.cw_thermalpowerstation.data.model.signalTitle
import com.example.cw_thermalpowerstation.ui.components.AlarmFlags
import com.example.cw_thermalpowerstation.ui.components.StationCard
import com.example.cw_thermalpowerstation.ui.components.StatusText

@Composable
internal fun AlarmsScreen(state: AlarmsUiState, onIncident: (String) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 880.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { message -> item { StatusText(message, MaterialTheme.colorScheme.error) } }
            if (!state.loading && state.error == null && state.entries.isEmpty()) {
                item { StationCard("Журнал порожній") { Text("Тривоги з’являться після реєстрації відхилення або trip.") } }
            }
            val (active, archived) = state.entries.partition { it.isActive }
            if (active.isNotEmpty()) {
                item { Text("Активні · ${active.size}", style = MaterialTheme.typography.titleMedium) }
                items(active, key = { it.incidentId }) { AlarmCard(it, onIncident) }
            }
            if (archived.isNotEmpty()) {
                item { Text("Архів · ${archived.size}", style = MaterialTheme.typography.titleMedium) }
                items(archived, key = { it.incidentId }) { AlarmCard(it, onIncident) }
            }
        }
    }
}

@Composable
private fun AlarmCard(alarm: AlarmEntity, onIncident: (String) -> Unit) {
    StationCard(alarm.signalTitle(),
        Modifier.clickable(onClickLabel = "Відкрити інцидент") { onIncident(alarm.incidentId) }) {
        AlarmFlags(alarm)
        Text(alarm.reason, style = MaterialTheme.typography.bodyMedium)
        Text(alarm.activatedAtUtc.localText(), style = MaterialTheme.typography.bodySmall)
    }
}
