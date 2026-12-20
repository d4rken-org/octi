package eu.darken.octi.notifications

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.darken.octi.module.core.ModuleData
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import eu.darken.octi.common.coroutine.AppScope
import eu.darken.octi.common.coroutine.DispatcherProvider
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.module.core.BaseModuleRepo
import kotlinx.coroutines.CoroutineScope
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemoteNotificationRepo @Inject constructor(
    @AppScope private val scope: CoroutineScope,
    dispatcherProvider: DispatcherProvider,
    settings: RemoteNotificationSettings,
    infoSource: RemoteNotificationSource,
    @ApplicationContext context: Context,
    private val sync: RemoteNotificationSync,
    cache: RemoteNotificationCache,
) : BaseModuleRepo<RemoteNotificationSnapshot>(
    tag = TAG,
    moduleId = RemoteNotificationModule.MODULE_ID,
    scope = scope,
    dispatcherProvider = dispatcherProvider,
    moduleSettings = settings,
    infoSource = infoSource,
    moduleSync = sync,
    moduleCache = cache,
) {

    // BaseModuleRepo stops publishing when disabled. Replace the previous remote
    // payload with an empty snapshot before discarding our cached copy.
    override suspend fun updateSelf(self: ModuleData<RemoteNotificationSnapshot>?) {
        if (self == null) {
            val previous = state.first().self
            if (previous != null && previous.data.notifications.isNotEmpty()) {
                try {
                    sync.sync(previous.copy(modifiedAt = Clock.System.now(), data = RemoteNotificationSnapshot()))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    eu.darken.octi.common.debug.Bugs.report(e)
                }
            }
        }
        super.updateSelf(self)
    }

    private val alertCounts = combine(state, context.notificationOptions) { current, options ->
        if (options.enabled && options.alerts) current.others.sumOf { it.data.notifications.size } else 0
    }.distinctUntilChanged().map { count -> showRemoteCount(context, count) }

    override val keepAlive = combine(super.keepAlive, alertCounts) { _, _ -> Unit }

    companion object {
        val TAG = logTag("Module", "RemoteNotification", "Repo")
    }
}
