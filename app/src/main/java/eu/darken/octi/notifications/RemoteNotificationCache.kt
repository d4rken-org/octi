package eu.darken.octi.notifications

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.darken.octi.common.coroutine.DispatcherProvider
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.module.core.BaseModuleCache
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemoteNotificationCache @Inject constructor(
    @ApplicationContext private val context: Context,
    dispatcherProvider: DispatcherProvider,
    serializer: RemoteNotificationSerializer,
    json: Json,
) : BaseModuleCache<RemoteNotificationSnapshot>(
    moduleId = RemoteNotificationModule.MODULE_ID,
    tag = TAG,
    dispatcherProvider = dispatcherProvider,
    context = context,
    moduleSerializer = serializer,
    json = json,
) {

    companion object {
        val TAG = logTag("Module", "RemoteNotification", "Cache")
    }
}
