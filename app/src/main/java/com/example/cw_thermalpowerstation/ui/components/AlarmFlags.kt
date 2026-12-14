package com.example.cw_thermalpowerstation.ui.components

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity

@Composable
internal fun AlarmFlags(alarm: AlarmEntity) {
    Text("Пріоритет ${alarm.priority} · ${if (alarm.isActive) "Активна" else "Нормалізована"}",
        color = if (alarm.priority == "C" && alarm.isActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
    Text(if (alarm.isAcknowledged) "Квитовано" else "Не квитовано", style = MaterialTheme.typography.labelMedium)
}
