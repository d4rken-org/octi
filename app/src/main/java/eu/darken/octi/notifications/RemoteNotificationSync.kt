package eu.darken.octi.notifications

import eu.darken.octi.common.coroutine.DispatcherProvider
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.module.core.BaseModuleSync
import eu.darken.octi.sync.core.SyncManager
import eu.darken.octi.sync.core.SyncSettings
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemoteNotificationSync @Inject constructor(
    dispatcherProvider: DispatcherProvider,
    syncSettings: SyncSettings,
    syncManager: SyncManager,
    serializer: RemoteNotificationSerializer,
) : BaseModuleSync<RemoteNotificationSnapshot>(
    tag = TAG,
    moduleId = RemoteNotificationModule.MODULE_ID,
    dispatcherProvider = dispatcherProvider,
    syncSettings = syncSettings,
    syncManager = syncManager,
    moduleSerializer = serializer,
) {

    companion object {
        val TAG = logTag("Module", "RemoteNotification", "Sync")
    }
}
