package com.example.cw_thermalpowerstation.ui.report

import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.model.ShiftReportDetails
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReceipt

data class ReportUiState(
    val loading: Boolean = true,
    val sessions: List<SessionEntity> = emptyList(),
    val sessionId: String? = null,
    val from: String = "",
    val to: String = "",
    val details: ShiftReportDetails? = null,
    val receipt: ShiftReceipt? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)
