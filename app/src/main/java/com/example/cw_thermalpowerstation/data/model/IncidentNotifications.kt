package com.example.cw_thermalpowerstation.data.model

data class CriticalIncident(val id: String, val reason: String, val trip: Boolean)

fun interface IncidentNotifier {
    fun publish(incident: CriticalIncident)
}
