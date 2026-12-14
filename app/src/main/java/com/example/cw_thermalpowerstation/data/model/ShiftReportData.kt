package com.example.cw_thermalpowerstation.data.model

import com.example.cw_thermalpowerstation.data.local.entity.SimulationEventEntity
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport

data class ShiftReportDetails(val report: ShiftReport, val events: List<SimulationEventEntity>)
