package eu.darken.octi.modules.meta.core

import eu.darken.octi.common.coroutine.AppScope
import eu.darken.octi.common.coroutine.DispatcherProvider
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.module.core.BaseModuleRepo
import eu.darken.octi.modules.meta.MetaModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach
import eu.darken.octi.sync.core.SyncSettings
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetaRepo @Inject constructor(
    @AppScope private val scope: CoroutineScope,
    dispatcherProvider: DispatcherProvider,
    metaSettings: MetaSettings,
    metaInfoSource: MetaInfoSource,
    metaSync: MetaSync,
    metaCache: MetaCache,
    syncSettings: SyncSettings,
) : BaseModuleRepo<MetaInfo>(
    tag = TAG,
    moduleId = MetaModule.MODULE_ID,
    scope = scope,
    dispatcherProvider = dispatcherProvider,
    moduleSettings = metaSettings,
    infoSource = metaInfoSource,
    moduleSync = metaSync,
    moduleCache = metaCache,
) {

    private val intervalChanges = combine(state, syncSettings.intervalMode.flow) { devices, mode ->
        val source = devices.others.singleOrNull {
            acceptsInterval(mode, it.deviceId.id, it.data.deviceId.id, it.data.sharedIntervalMinutes)
        }
        mode to source?.data?.sharedIntervalMinutes
    }.distinctUntilChanged().onEach { (mode, minutes) ->
        if (minutes != null) syncSettings.dataStore.edit { prefs ->
            // Recheck the selection in the same transaction to avoid overriding a local edit.
            if (prefs[stringPreferencesKey("sync.background.interval.mode")] == mode) {
                prefs[intPreferencesKey("sync.background.interval.minutes")] = minutes
            }
        }
    }

    override val keepAlive = combine(super.keepAlive, intervalChanges) { _, _ -> Unit }

    companion object {
        val TAG = logTag("Module", "Meta", "Repo")
    }
}

internal fun acceptsInterval(mode: String, sender: String, declared: String, minutes: Int?): Boolean =
    sender.isNotBlank() && sender == declared && mode == "follow:$sender" &&
        minutes != null && minutes in 15..2880
