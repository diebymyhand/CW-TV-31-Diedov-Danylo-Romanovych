package com.example.cw_thermalpowerstation.di

import android.content.Context
import androidx.room.Room
import com.example.cw_thermalpowerstation.data.local.CcgtDatabase
import com.example.cw_thermalpowerstation.data.local.RoomSimulatorSource
import com.example.cw_thermalpowerstation.data.remote.CcgtApiService
import com.example.cw_thermalpowerstation.data.remote.LocalSimulatorInterceptor
import com.example.cw_thermalpowerstation.data.repository.AlarmRepository
import com.example.cw_thermalpowerstation.data.repository.DispatchRepository
import com.example.cw_thermalpowerstation.data.repository.RepositoryConsoleData
import com.example.cw_thermalpowerstation.data.repository.ShiftRepository
import com.example.cw_thermalpowerstation.data.repository.TelemetryRepository
import com.example.cw_thermalpowerstation.notification.CcgtNotificationManager
import kotlinx.coroutines.CoroutineScope

class CcgtRepositories(context: Context, scope: CoroutineScope) {
    private val database = Room.databaseBuilder(context.applicationContext, CcgtDatabase::class.java, "ccgt.db")
        .addMigrations(CcgtDatabase.MIGRATION_1_2)
        .build()
    val alarms = AlarmRepository(database)
    val telemetry = TelemetryRepository(database, alarms, CcgtNotificationManager(context))
    val dispatch = DispatchRepository(database, telemetry, scope)
    val console by lazy { RepositoryConsoleData(dispatch, telemetry, alarms, shifts) }
    val shifts = ShiftRepository(database, CcgtApiService.create(
        "https://ccgt.invalid/",
        LocalSimulatorInterceptor(RoomSimulatorSource(database)),
    ))
}
