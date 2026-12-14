package com.example.cw_thermalpowerstation.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.cw_thermalpowerstation.data.local.entity.AlarmEntity
import com.example.cw_thermalpowerstation.data.local.entity.CommandEntity
import com.example.cw_thermalpowerstation.data.local.entity.PowerUnitEntity
import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.local.entity.ShiftReceiptEntity
import com.example.cw_thermalpowerstation.data.local.entity.SimulationEventEntity
import com.example.cw_thermalpowerstation.data.local.entity.TelemetryEntity

@Database(
    entities = [
        PowerUnitEntity::class, SessionEntity::class, TelemetryEntity::class, AlarmEntity::class,
        CommandEntity::class, SimulationEventEntity::class, ShiftReceiptEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
@TypeConverters(UtcTimeConverters::class)
abstract class CcgtDatabase : RoomDatabase() {
    abstract fun ccgt(): CcgtDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE telemetry ADD COLUMN controlExpected REAL")
                db.execSQL("ALTER TABLE telemetry ADD COLUMN controlScale REAL")
            }
        }
    }
}
