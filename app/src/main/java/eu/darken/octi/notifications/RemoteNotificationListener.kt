package eu.darken.octi.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Local, metadata-only capture foundation. Disabled until explicitly configured.
 * Nothing is persisted or transmitted by this service.
 */
class RemoteNotificationListener : NotificationListenerService() {

    private val scope = MainScope()
    private var allowed = emptySet<String>()
    private var connected = false

    override fun onCreate() {
        super.onCreate()
        notificationOptions.onEach {
            allowed = if (it.enabled) it.packages else emptySet()
            refresh()
        }.launchIn(scope)
    }

    override fun onDestroy() {
        scope.cancel()
        snapshots.value = emptyMap()
        super.onDestroy()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        refresh()
    }

    override fun onListenerDisconnected() {
        connected = false
        snapshots.value = emptyMap()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        snapshots.update { it - sbn.key }
    }

    private fun refresh() {
        if (!connected || allowed.isEmpty()) {
            snapshots.value = emptyMap()
            return
        }
        snapshots.value = try {
            activeNotifications.orEmpty().asSequence()
                .filter { it.packageName != packageName && it.packageName in allowed }
                .filter { !it.isOngoing && it.notification.visibility != Notification.VISIBILITY_SECRET }
                .associate { it.key to NotificationMetadata(it.packageName, it.postTime) }
        } catch (_: SecurityException) {
            emptyMap()
        }
    }

    data class NotificationMetadata(val packageName: String, val postedAtMillis: Long)

    companion object {
        private val snapshots = MutableStateFlow<Map<String, NotificationMetadata>>(emptyMap())
        val notifications = snapshots.asStateFlow()
    }
}
