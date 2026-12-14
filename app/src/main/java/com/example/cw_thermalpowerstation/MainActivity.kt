package com.example.cw_thermalpowerstation

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.cw_thermalpowerstation.notification.CcgtNotificationManager
import com.example.cw_thermalpowerstation.ui.navigation.DispatcherNavigation
import com.example.cw_thermalpowerstation.ui.theme.CW_ThermalPowerStationTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

class MainActivity : ComponentActivity() {
    private val incidentRequests = Channel<String>(Channel.CONFLATED)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openFromIntent(intent)
        val data = (application as CcgtApplication).repositories.console
        setContent {
            CW_ThermalPowerStationTheme {
                DispatcherNavigation(data, incidentRequests.receiveAsFlow())
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFromIntent(intent)
    }

    private fun openFromIntent(intent: Intent) {
        CcgtNotificationManager.incidentFromIntent(intent)?.let(incidentRequests::trySend)
    }
}
