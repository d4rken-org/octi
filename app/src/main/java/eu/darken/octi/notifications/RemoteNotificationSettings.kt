package eu.darken.octi.notifications

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.darken.octi.common.datastore.createValue
import eu.darken.octi.module.core.ModuleInfoSource
import eu.darken.octi.module.core.ModuleSettings
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.notificationStore by preferencesDataStore(name = "remote_notifications")
private const val ENABLED = "enabled"
private val enabledKey = booleanPreferencesKey(ENABLED)
private val packagesKey = stringSetPreferencesKey("packages")
private val alertsKey = booleanPreferencesKey("alerts")

internal data class NotificationOptions(
    val enabled: Boolean,
    val packages: Set<String>,
    val alerts: Boolean,
)

internal fun NotificationOptions.snapshot(items: Map<String, RemoteNotificationListener.NotificationMetadata>) =
    RemoteNotificationSnapshot.fromLocal(items.filterValues { enabled && it.packageName in packages })

internal val Context.notificationOptions
    get() = notificationStore.data.map {
        NotificationOptions(it[enabledKey] == true, it[packagesKey].orEmpty(), it[alertsKey] == true)
    }

internal suspend fun Context.saveNotificationOptions(options: NotificationOptions) {
    notificationStore.edit {
        it[enabledKey] = options.enabled
        it[packagesKey] = options.packages - packageName
        it[alertsKey] = options.alerts
    }
}

@Singleton
class RemoteNotificationSettings @Inject constructor(
    @ApplicationContext context: Context,
) : ModuleSettings {
    override val isEnabled = context.notificationStore.createValue(ENABLED, false)
}

class RemoteNotificationSource @Inject constructor(
    @ApplicationContext context: Context,
) : ModuleInfoSource<RemoteNotificationSnapshot> {
    override val info = combine(context.notificationOptions, RemoteNotificationListener.notifications) { options, items ->
        options.snapshot(items)
    }
}
