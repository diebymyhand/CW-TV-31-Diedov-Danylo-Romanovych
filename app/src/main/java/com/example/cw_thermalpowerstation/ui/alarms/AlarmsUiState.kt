package com.example.cw_thermalpowerstation.ui.alarms

import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole

data class AlarmsUiState(
    val entries: List<AlarmEntity> = emptyList(),
    val incident: AlarmEntity? = null,
    val role: DispatcherRole = DispatcherRole.DISPATCHER,
    val loading: Boolean = true,
    val busy: Boolean = false,
    val feedback: String? = null,
    val error: String? = null,
)
