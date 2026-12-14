package com.example.cw_thermalpowerstation.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.cw_thermalpowerstation.MainActivity
import com.example.cw_thermalpowerstation.data.model.CriticalIncident
import com.example.cw_thermalpowerstation.data.model.IncidentNotifier

class CcgtNotificationManager(context: Context) : IncidentNotifier {
    private val app = context.applicationContext
    private val manager = app.getSystemService(NotificationManager::class.java)

    override fun publish(incident: CriticalIncident) {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Критичні події ПГУ", NotificationManager.IMPORTANCE_HIGH),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
        ) return

        val intent = Intent(app, MainActivity::class.java)
            .setAction(OPEN_INCIDENT)
            .setData(Uri.Builder().scheme("ccgt").authority("incident").appendPath(incident.id).build())
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_INCIDENT_ID, incident.id)
        val open = PendingIntent.getActivity(app, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = if (incident.trip) "Аварійне відключення ПГУ" else "Критична тривога ПГУ"
        val notification = Notification.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(incident.reason)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        try {
            manager.notify(incident.id, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // The permission can be revoked between the check and publication.
        }
    }

    companion object {
        const val EXTRA_INCIDENT_ID = "incidentId"

        fun incidentFromIntent(intent: Intent): String? {
            if (intent.action != OPEN_INCIDENT) return null
            val uri = intent.data ?: return null
            if (uri.scheme != "ccgt" || uri.authority != "incident") return null
            val id = uri.pathSegments.singleOrNull() ?: return null
            return id.takeIf { it.isNotBlank() && it.length <= 200 && it == intent.getStringExtra(EXTRA_INCIDENT_ID) }
        }
        private const val CHANNEL_ID = "ccgt-critical-events"
        private const val OPEN_INCIDENT = "com.example.cw_thermalpowerstation.OPEN_INCIDENT"
        private const val NOTIFICATION_ID = 1
    }
}
