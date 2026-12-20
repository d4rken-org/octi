package eu.darken.octi.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import eu.darken.octi.R

private const val CHANNEL = "remote_notifications"

internal fun showRemoteCount(context: Context, count: Int) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (count == 0) {
        manager.cancel(CHANNEL, 1)
        return
    }
    if (Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val label = context.getString(R.string.remote_notifications_label)
    if (Build.VERSION.SDK_INT >= 26) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, label, NotificationManager.IMPORTANCE_DEFAULT))
    }
    val notification = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(label)
        .setContentText(context.getString(R.string.remote_notifications_count, count))
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setOnlyAlertOnce(true)
        .build()
    try {
        manager.notify(CHANNEL, 1, notification)
    } catch (_: SecurityException) {
        // Notification permission may have changed since the check.
    }
}
