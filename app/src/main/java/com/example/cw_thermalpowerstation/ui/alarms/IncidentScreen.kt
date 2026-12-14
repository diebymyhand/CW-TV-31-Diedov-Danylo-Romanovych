package com.example.cw_thermalpowerstation.ui.alarms

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.cw_thermalpowerstation.data.model.localText
import com.example.cw_thermalpowerstation.data.model.signalTitle
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.ui.components.AlarmFlags
import com.example.cw_thermalpowerstation.ui.components.StationCard
import com.example.cw_thermalpowerstation.ui.components.StationPage
import com.example.cw_thermalpowerstation.ui.components.StatusText
import com.example.cw_thermalpowerstation.ui.components.observerMessage
import java.time.Instant

@Composable
internal fun IncidentDetailScreen(state: AlarmsUiState, acknowledge: () -> Unit) {
    StationPage {
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { StatusText(it, MaterialTheme.colorScheme.error) }
        val alarm = state.incident
        if (alarm == null) {
            if (!state.loading && state.error == null) Text("Інцидент не знайдено.")
            return@StationPage
        }
        StationCard(alarm.signalTitle()) {
            AlarmFlags(alarm)
            Text(alarm.reason)
            Text("Інцидент · ${alarm.incidentId}", style = MaterialTheme.typography.bodySmall)
            alarm.ruleVersion?.let { Text("Версія правила · $it") }
            TimeField("Активація", alarm.activatedAtUtc)
            TimeField("Квитування", alarm.acknowledgedAtUtc)
            TimeField("Нормалізація", alarm.normalizedAtUtc)
            alarm.acknowledgedBy?.let { Text("Квитував · $it") }
            if (state.role == DispatcherRole.OBSERVER && !alarm.isAcknowledged) StatusText(observerMessage)
            if (!alarm.isAcknowledged) Button(acknowledge,
                enabled = !state.busy && state.role == DispatcherRole.DISPATCHER) { Text("Квитувати") }
            state.feedback?.let { StatusText(it) }
        }
    }
}

@Composable
private fun TimeField(title: String, value: Instant?) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        if (value == null) Text("—") else {
            Text("UTC · $value", style = MaterialTheme.typography.bodySmall)
            Text("Місцевий час · ${value.localText()}", style = MaterialTheme.typography.bodySmall)
        }
    }
}
