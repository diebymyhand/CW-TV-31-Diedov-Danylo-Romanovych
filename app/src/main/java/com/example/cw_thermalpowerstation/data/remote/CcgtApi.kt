package com.example.cw_thermalpowerstation.data.remote

import com.example.cw_thermalpowerstation.data.remote.dto.AmbientConditions
import com.example.cw_thermalpowerstation.data.remote.dto.LoadSchedule
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReceipt
import com.example.cw_thermalpowerstation.data.remote.dto.ShiftReport
import com.google.gson.Gson
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface CcgtApiService {
    @GET("units/{unitId}/load-schedule")
    suspend fun loadSchedule(@Path("unitId") unitId: String): LoadSchedule

    @GET("units/{unitId}/ambient")
    suspend fun ambient(@Path("unitId") unitId: String): AmbientConditions

    @POST("shift-reports")
    suspend fun submitReport(@Body report: ShiftReport): ShiftReceipt

    companion object {
        fun create(baseUrl: String, interceptor: Interceptor? = null, gson: Gson = Gson()): CcgtApiService {
            val client = OkHttpClient.Builder()
                .retryOnConnectionFailure(false)
                .apply { interceptor?.let(::addInterceptor) }
                .build()
            return Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(CcgtApiService::class.java)
        }
    }
}
