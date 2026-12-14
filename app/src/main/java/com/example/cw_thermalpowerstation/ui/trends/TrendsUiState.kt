package com.example.cw_thermalpowerstation.ui.trends

import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity
import com.example.cw_thermalpowerstation.data.remote.dto.LoadPoint
import com.example.cw_thermalpowerstation.simulator.model.Signal
import java.time.Instant

internal val trendSignals = listOf(Signal.NET_POWER, Signal.GT_EXHAUST_TEMPERATURE, Signal.NET_LHV_EFFICIENCY)

data class TrendsUiState(
    val loading: Boolean = true,
    val session: SessionEntity? = null,
    val history: Map<Signal, List<TelemetryEntity>> = emptyMap(),
    val plan: List<LoadPoint> = emptyList(),
    val liveTime: Instant? = null,
    val gapActive: Boolean = false,
    val error: String? = null,
    val planError: String? = null,
)
