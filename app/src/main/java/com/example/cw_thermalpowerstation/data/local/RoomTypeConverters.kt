package com.example.cw_thermalpowerstation.data.local

import androidx.room.TypeConverter
import java.time.Instant

class UtcTimeConverters {
    @TypeConverter
    fun fromEpochMillis(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun toEpochMillis(value: Instant?): Long? = value?.toEpochMilli()
}
