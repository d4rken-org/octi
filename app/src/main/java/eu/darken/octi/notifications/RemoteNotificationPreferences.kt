package eu.darken.octi.notifications

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import eu.darken.octi.R
import eu.darken.octi.common.settings.SettingsBaseItem
import kotlinx.coroutines.launch

@Composable
internal fun RemoteNotificationPreferences() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val title = stringResource(R.string.remote_notifications_label)
    SettingsBaseItem(
        title = title,
        subtitle = stringResource(R.string.remote_notifications_summary),
        icon = Icons.TwoTone.Notifications,
        onClick = { open = true },
    )
    if (!open) return
    val current by remember(context) { context.notificationOptions }.collectAsState(initial = null)
    val options = current ?: return
    var enabled by remember { mutableStateOf(options.enabled) }
    var alerts by remember { mutableStateOf(options.alerts) }
    var packages by remember { mutableStateOf(options.packages.sorted().joinToString(", ")) }
    val scope = rememberCoroutineScope()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { alerts = it }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.remote_notifications_disclosure))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(enabled, { enabled = it })
                    Text(stringResource(R.string.remote_notifications_enable))
                }
                OutlinedTextField(
                    value = packages, onValueChange = { packages = it }, enabled = enabled,
                    label = { Text(stringResource(R.string.remote_notifications_packages)) },
                    placeholder = { Text("com.example.app, org.example.chat") },
                )
                val access = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                TextButton(enabled = enabled, onClick = {
                    try {
                        context.startActivity(access)
                    } catch (_: android.content.ActivityNotFoundException) {
                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                }) { Text(stringResource(R.string.remote_notifications_access)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(alerts, { checked ->
                        if (checked && Build.VERSION.SDK_INT >= 33) {
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else alerts = checked
                    }, enabled = enabled)
                    Text(stringResource(R.string.remote_notifications_alerts))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val selected = packages.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                scope.launch {
                    context.applicationContext.saveNotificationOptions(NotificationOptions(enabled, selected, alerts))
                    open = false
                }
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
