package dev.lighthome

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tracks how many user-visible, clearable notifications each package currently has. */
class NotificationDotsService : NotificationListenerService() {

    override fun onListenerConnected() = recompute()
    override fun onListenerDisconnected() { _notified.value = emptyMap() }
    override fun onNotificationPosted(sbn: StatusBarNotification) = recompute()
    override fun onNotificationRemoved(sbn: StatusBarNotification) = recompute()

    private fun recompute() {
        val active = try { activeNotifications } catch (_: SecurityException) { null }
        _notified.value = active.orEmpty()
            .filter { it.isClearable && !it.isOngoing && it.packageName != packageName }
            .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .groupingBy { it.packageName }.eachCount()
    }

    companion object {
        private val _notified = MutableStateFlow<Map<String, Int>>(emptyMap())
        val notifiedPackages: StateFlow<Map<String, Int>> = _notified.asStateFlow()

        fun isGranted(context: Context): Boolean =
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        fun rebind(context: Context) =
            requestRebind(ComponentName(context, NotificationDotsService::class.java))
    }
}
