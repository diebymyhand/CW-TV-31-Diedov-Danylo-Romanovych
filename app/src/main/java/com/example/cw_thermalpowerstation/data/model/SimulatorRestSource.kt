package com.example.cw_thermalpowerstation.data.model

import com.example.cw_thermalpowerstation.data.remote.dto.AmbientConditions
import com.example.cw_thermalpowerstation.data.remote.dto.LoadSchedule
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReceipt
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport

data class LocalSimulatorSnapshot(val loadSchedule: LoadSchedule, val ambient: AmbientConditions)

sealed interface ReceiptSubmission {
    data class Accepted(val receipt: ShiftReceipt) : ReceiptSubmission
    data object UnknownSession : ReceiptSubmission
    data object Conflict : ReceiptSubmission
}

interface LocalSimulatorSource {
    suspend fun snapshot(unitId: String): LocalSimulatorSnapshot?
    suspend fun accept(report: ShiftReport): ReceiptSubmission
}
