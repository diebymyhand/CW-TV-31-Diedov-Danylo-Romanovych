package com.example.cw_thermalpowerstation.ui.overview

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.cw_thermalpowerstation.data.local.entity.StoredSessionStatus
import com.example.cw_thermalpowerstation.data.model.displayUnit
import com.example.cw_thermalpowerstation.data.model.formatted
import com.example.cw_thermalpowerstation.data.model.localText
import com.example.cw_thermalpowerstation.data.model.title
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.Fault
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.ui.components.Metric
import com.example.cw_thermalpowerstation.ui.components.SignalMetric
import com.example.cw_thermalpowerstation.ui.components.StationCard
import com.example.cw_thermalpowerstation.ui.components.StationPage
import com.example.cw_thermalpowerstation.ui.components.StatusText
import com.example.cw_thermalpowerstation.ui.components.TurbineIndicator
import com.example.cw_thermalpowerstation.ui.components.observerMessage
import java.time.Instant

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverviewScreen(
    state: OverviewUiState,
    model: OverviewViewModel,
    requestNotifications: (() -> Unit)?,
) {
    var load by rememberSaveable { mutableStateOf("649") }
    var seed by rememberSaveable { mutableStateOf("42") }
    val mode = state.unit?.mode?.let(OperatingMode::valueOf)
    val active = state.snapshot != null
    val canCommand = state.role == DispatcherRole.DISPATCHER && !state.busy && state.unit != null

    StationPage {
        StationCard("Енергоблок ПГУ") {
            Text(mode?.title ?: "Очікування стану блока", style = MaterialTheme.typography.headlineMedium)
            val sessionText = when (state.session?.status) {
                StoredSessionStatus.ACTIVE -> "Активна"
                StoredSessionStatus.INTERRUPTED -> "Перервана"
                StoredSessionStatus.COMPLETED -> "Завершена"
                null -> "Ще не запускалася"
            }
            Text("Сесія · $sessionText")
            state.session?.let { Text("${it.scenarioId} · seed ${it.seed}", style = MaterialTheme.typography.bodySmall) }
            Text("Активні тривоги · ${state.activeAlarmCount}", color = if (state.activeAlarmCount > 0)
                MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { StatusText(it, MaterialTheme.colorScheme.error) }
        }

        StationCard("Потужність і паливо") {
            listOf(Signal.NET_POWER, Signal.GAS_FLOW, Signal.GAS_PRESSURE, Signal.NET_LHV_EFFICIENCY).forEach { signal ->
                SignalMetric(signal, state.readings[signal], state.snapshot?.assessments?.get(signal)?.severity, mode)
            }
        }

        StationCard("Керування") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DispatcherRole.entries.forEach { role ->
                    FilterChip(state.role == role, { model.selectRole(role) },
                        label = { Text(if (role == DispatcherRole.DISPATCHER) "Диспетчер" else "Спостерігач") })
                }
            }
            if (state.role == DispatcherRole.OBSERVER) StatusText(observerMessage)
            OutlinedTextField(seed, { seed = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Початкове число (seed)") }, enabled = canCommand && !active,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ model.startSession(seed) }, enabled = canCommand && !active) { Text("Запустити сесію") }
                OutlinedButton({ model.submit(DispatchAction.StopSession) }, enabled = canCommand && active) {
                    Text("Завершити сесію")
                }
            }
            HorizontalDivider()
            OutlinedTextField(load, { load = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Завдання потужності, МВт") },
                supportingText = { Text("Діапазон 77,88–649 МВт") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), enabled = canCommand && active)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ model.setLoad(load, startup = true) }, enabled = canCommand && active && mode == OperatingMode.STOPPED) {
                    Text("Пуск")
                }
                OutlinedButton({ model.setLoad(load, startup = false) },
                    enabled = canCommand && active && mode == OperatingMode.ON_LOAD) { Text("Змінити навантаження") }
                OutlinedButton({ model.submit(DispatchAction.Stop) },
                    enabled = canCommand && active && mode in listOf(OperatingMode.STARTING, OperatingMode.ON_LOAD)) {
                    Text("Зупинити блок")
                }
                if (mode == OperatingMode.TRIPPED) OutlinedButton({ model.submit(DispatchAction.ResetTrip) },
                    enabled = canCommand && active) { Text("Скинути стан trip") }
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.feedback?.takeUnless { state.feedbackForFault }?.let { StatusText(it) }
        }

        StationCard("Навчальні несправності") {
            if (!active) Text("Доступні після запуску сесії.")
            Fault.entries.filter { it != Fault.TRIP }.forEach { fault ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(fault.title, Modifier.weight(1f))
                    Switch(state.snapshot?.faults?.contains(fault) == true,
                        { model.submit(DispatchAction.InjectFault(fault, it)) }, enabled = canCommand && active)
                }
            }
            OutlinedButton({ model.submit(DispatchAction.InjectFault(Fault.TRIP)) },
                enabled = canCommand && active && mode != OperatingMode.TRIPPED) { Text(Fault.TRIP.title) }
            state.feedback?.takeIf { state.feedbackForFault }?.let { StatusText(it) }
        }

        StationCard("Вузли ПГУ") {
            val power = state.readings[Signal.NET_POWER]?.lastValidMeasurement?.value
            val vibration = state.readings[Signal.SHAFT_VIBRATION]?.lastValidMeasurement?.value
            TurbineIndicator(power, mode)
            Text("Паливний газ → ГТ → Котел-утилізатор → ПТ → Конденсатор")
            Text("ГТ і ПТ → Спільний генератор")
            Text("Вал · ${vibration?.formatted() ?: "—"} ${Signal.SHAFT_VIBRATION.displayUnit}")
        }

        StationCard("Параметри контурів") {
            Signal.entries.filterNot { it in setOf(Signal.NET_POWER, Signal.GAS_FLOW, Signal.GAS_PRESSURE,
                Signal.NET_LHV_EFFICIENCY) }.forEach { signal ->
                SignalMetric(signal, state.readings[signal], state.snapshot?.assessments?.get(signal)?.severity, mode)
            }
        }

        StationCard("Метеоумови на вході ГТ") {
            state.weather?.let { weather ->
                Metric("Температура довкілля", weather.temperatureC.formatted(), "°C")
                Metric("Тиск довкілля", weather.pressureKpa.formatted(2), "кПа абс.")
                val at = runCatching { Instant.parse(weather.measuredAtUtc) }.getOrNull()
                Text(at?.localText() ?: weather.measuredAtUtc, style = MaterialTheme.typography.bodySmall)
            } ?: Text(state.weatherError ?: if (state.session == null) "Потрібна сесія симуляції" else "Очікування метеоумов")
        }
        if (requestNotifications != null) {
            OutlinedButton(requestNotifications, Modifier.fillMaxWidth()) { Text("Дозволити критичні сповіщення") }
        }
    }
}
