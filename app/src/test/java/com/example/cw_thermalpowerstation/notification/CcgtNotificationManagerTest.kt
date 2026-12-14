package com.example.cw_thermalpowerstation.notification

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import com.example.cw_thermalpowerstation.MainActivity
import com.example.cw_thermalpowerstation.data.model.CriticalIncident
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CcgtNotificationManagerTest {
    @Test
    fun permissionAndIncidentIdentityControlDelivery() {
        val app = RuntimeEnvironment.getApplication()
        val system = app.getSystemService(NotificationManager::class.java)
        val notifier = CcgtNotificationManager(app)
        val incident = CriticalIncident("session:12", "Critical test", trip = true)
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.publish(incident)
        assertTrue(system.activeNotifications.isEmpty())

        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.publish(incident)
        notifier.publish(incident)
        val posted = system.activeNotifications.single()
        assertEquals(incident.id, posted.tag)
        assertEquals(NotificationManager.IMPORTANCE_HIGH,
            system.getNotificationChannel(posted.notification.channelId).importance)
        val intent = shadowOf(posted.notification.contentIntent).savedIntent
        assertEquals(incident.id, intent.getStringExtra(CcgtNotificationManager.EXTRA_INCIDENT_ID))
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(incident.id, CcgtNotificationManager.incidentFromIntent(intent))
    }
}
