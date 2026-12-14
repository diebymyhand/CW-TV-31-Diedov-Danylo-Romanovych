package com.example.cw_thermalpowerstation.ui.overview

import com.example.cw_thermalpowerstation.data.local.entity.PowerUnitEntity
import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.model.SignalReading
import com.example.cw_thermalpowerstation.data.remote.dto.AmbientConditions
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationSnapshot

data class OverviewUiState(
    val loading: Boolean = true,
    val unit: PowerUnitEntity? = null,
    val session: SessionEntity? = null,
    val snapshot: SimulationSnapshot? = null,
    val readings: Map<Signal, SignalReading> = emptyMap(),
    val activeAlarmCount: Int = 0,
    val weather: AmbientConditions? = null,
    val weatherError: String? = null,
    val role: DispatcherRole = DispatcherRole.DISPATCHER,
    val busy: Boolean = false,
    val feedback: String? = null,
    val feedbackForFault: Boolean = false,
    val error: String? = null,
)
