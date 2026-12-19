package eu.darken.octi.common.theming

import androidx.appcompat.app.AppCompatDelegate
import eu.darken.octi.common.coroutine.AppScope
import eu.darken.octi.common.debug.logging.log
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.common.flow.setupCommonEventHandlers
import eu.darken.octi.main.core.AppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Theming @Inject constructor(
    @AppScope private val appScope: CoroutineScope,
    private val appTheme: AppTheme,
) {

    fun setup() {
        log(TAG) { "setup()" }

        appTheme.current.mode.applyMode()

        appTheme.state.map { it.mode }.distinctUntilChanged()
            .onEach { it.applyMode() }
            .setupCommonEventHandlers(TAG) { "themeMode" }
            .launchIn(appScope)
    }

    private fun ThemeMode.applyMode() = when (this) {
        ThemeMode.SYSTEM -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        ThemeMode.DARK -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        ThemeMode.LIGHT -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
    }

    companion object {
        private val TAG = logTag("Theming")
    }
}
