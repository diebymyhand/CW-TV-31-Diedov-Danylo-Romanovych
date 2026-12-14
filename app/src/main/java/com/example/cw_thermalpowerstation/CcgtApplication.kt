package com.example.cw_thermalpowerstation

import android.app.Application
import android.util.Log
import com.example.cw_thermalpowerstation.di.CcgtRepositories
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CcgtApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repositories by lazy { CcgtRepositories(this, scope) }

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            while (isActive) {
                try {
                    // The first pass recovers abandoned sessions even if the user never opens a screen.
                    repositories.dispatch.advance()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.e("CcgtApplication", "Unable to persist simulation step", error)
                }
                delay(1_000)
            }
        }
    }
}
