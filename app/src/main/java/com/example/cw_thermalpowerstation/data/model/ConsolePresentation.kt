package com.example.cw_thermalpowerstation.data.model

import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity
import com.example.cw_thermalpowerstation.data.local.entity.SimulationEventEntity
import com.example.cw_thermalpowerstation.simulator.model.Fault
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.Signal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val Signal.title: String get() = when (this) {
    Signal.NET_POWER -> "Потужність нетто"
    Signal.GAS_PRESSURE -> "Тиск паливного газу"
    Signal.GAS_FLOW -> "Витрата паливного газу"
    Signal.GT_EXHAUST_TEMPERATURE -> "Температура вихлопу ГТ"
    Signal.SHAFT_VIBRATION -> "Відносна вібрація вала"
    Signal.STEAM_PRESSURE -> "Тиск свіжої пари ВТ"
    Signal.STEAM_TEMPERATURE -> "Температура свіжої пари ВТ"
    Signal.NET_LHV_EFFICIENCY -> "ККД нетто за LHV"
    Signal.NOX -> "NOₓ у вихлопі"
    Signal.CO -> "CO у вихлопі"
    Signal.CONDENSER_PRESSURE -> "Тиск у конденсаторі"
}

internal val Signal.displayUnit: String get() = when (this) {
    Signal.NET_POWER -> "МВт"
    Signal.GAS_PRESSURE, Signal.STEAM_PRESSURE -> "МПа абс."
    Signal.GAS_FLOW -> "кг/год"
    Signal.SHAFT_VIBRATION -> "мкм пік–пік"
    Signal.NOX, Signal.CO -> "мг/Нм³"
    Signal.CONDENSER_PRESSURE -> "кПа абс."
    else -> unit.symbol
}

internal val OperatingMode.title: String get() = when (this) {
    OperatingMode.STOPPED -> "Зупинено"
    OperatingMode.STARTING -> "Пуск"
    OperatingMode.ON_LOAD -> "Робота на навантаженні"
    OperatingMode.STOPPING -> "Зупинка"
    OperatingMode.TRIPPED -> "Аварійне відключення"
}

internal val Fault.title: String get() = when (this) {
    Fault.EXHAUST_OVERHEAT -> "Перегрів вихлопу"
    Fault.SHAFT_VIBRATION -> "Зростання вібрації"
    Fault.LOW_GAS_PRESSURE -> "Падіння тиску газу"
    Fault.HIGH_NOX -> "Зростання NOₓ"
    Fault.TELEMETRY_GAP -> "Прогалина телеметрії"
    Fault.TRIP -> "Аварійне відключення (trip)"
}

internal val MeasurementQuality.title: String get() = when (this) {
    MeasurementQuality.GOOD -> "Валідний"
    MeasurementQuality.SUSPECT -> "Сумнівний"
    MeasurementQuality.INVALID -> "Некоректний"
    MeasurementQuality.MISSING -> "Дані відсутні"
    MeasurementQuality.STALE -> "Дані застаріли"
    MeasurementQuality.NOT_APPLICABLE -> "Не застосовується"
}

internal fun AlarmEntity.signalTitle() =
    Signal.entries.firstOrNull { it.id == signalId }?.title ?: "Аварійне відключення (trip)"

internal fun SimulationEventEntity.eventTitle(): String = when (kind) {
    "UNIT_CHANGED" -> "Стан блока · ${OperatingMode.entries.firstOrNull { it.name == details }?.title ?: details}"
    "ALARM_CHANGED" -> "Зміна тривоги · $details"
    "TRIP" -> "Аварійне відключення (trip)"
    "TELEMETRY_GAP" -> if (details == "true") "Прогалина телеметрії" else "Телеметрію відновлено"
    "CORRELATED_DEVIATION" -> "Спільне відхилення · $details"
    "SESSION_INTERRUPTED" -> "Сесію перервано"
    "SESSION_COMPLETED" -> "Сесію завершено"
    else -> kind
}

internal fun Double.formatted(digits: Int = 1): String =
    "%,.${digits}f".format(Locale.forLanguageTag("uk-UA"), this)

internal fun Instant.localText(zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss XXX").withZone(zone).format(this)
