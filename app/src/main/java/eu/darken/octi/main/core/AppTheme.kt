package eu.darken.octi.main.core

import eu.darken.octi.common.coroutine.AppScope
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.common.flow.setupCommonEventHandlers
import eu.darken.octi.common.theming.ThemeSettings
import eu.darken.octi.common.theming.ThemeState
import eu.darken.octi.common.upgrade.UpgradeRepo
import eu.darken.octi.common.upgrade.proAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The theme the app shows. Theme settings need Pro, so without it the defaults apply; the stored
 * choices stay untouched for when Pro comes back.
 */
@Singleton
class AppTheme @Inject constructor(
    @AppScope appScope: CoroutineScope,
    generalSettings: GeneralSettings,
    upgradeRepo: UpgradeRepo,
) : ThemeSettings {

    val state: StateFlow<ThemeState> = combine(
        generalSettings.themeState,
        upgradeRepo.proAccess(),
    ) { stored, isPro -> effectiveTheme(stored, isPro) }
        .setupCommonEventHandlers(TAG) { "state" }
        .stateIn(
            appScope,
            SharingStarted.Eagerly,
            // The first activity is themed from this before any flow runs: wait briefly for the first
            // entitlement answer rather than guess either way.
            effectiveTheme(
                generalSettings.themeStateBlocking,
                runBlocking { withTimeoutOrNull(FIRST_ANSWER_MS) { upgradeRepo.proAccess().first() } } ?: false,
            ),
        )

    override val themeState: StateFlow<ThemeState>
        get() = state

    /** For callers that can't suspend, e.g. activity creation. */
    val current: ThemeState
        get() = state.value

    private companion object {
        val TAG = logTag("Theming", "AppTheme")
        const val FIRST_ANSWER_MS = 500L
    }
}

fun effectiveTheme(stored: ThemeState, isPro: Boolean): ThemeState = if (isPro) stored else ThemeState()
