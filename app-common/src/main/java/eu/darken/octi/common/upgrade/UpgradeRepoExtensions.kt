package eu.darken.octi.common.upgrade

import eu.darken.octi.common.debug.logging.Logging.Priority.WARN
import eu.darken.octi.common.debug.logging.asLog
import eu.darken.octi.common.debug.logging.log
import eu.darken.octi.common.debug.logging.logTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val TAG = logTag("Upgrade", "Repo", "Extensions")

suspend fun UpgradeRepo.isPro(): Boolean = upgradeInfo.first().isPro

/** Settled and not Pro: the widget lock and the dashboard device limit. */
fun UpgradeRepo.Info.isHardLocked(): Boolean = isSettled && !isPro

/**
 * The Pro check for every gate, tap handlers and background paths alike. [UpgradeRepo.Info.isPro]
 * decides; this only bounds the wait for a repo that hasn't settled. After [timeout] the latest Info
 * decides. Nothing read at all, or a failed read, is free.
 */
suspend fun UpgradeRepo.hasProAccess(timeout: Duration = 3.seconds): Boolean = try {
    var latest: UpgradeRepo.Info? = null
    val decided = withTimeoutOrNull(timeout) {
        upgradeInfo.first { info ->
            latest = info
            info.isPro || info.isSettled
        }
    }
    (decided ?: latest)?.isPro ?: false
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    log(TAG, WARN) { "hasProAccess() failed, denying: ${e.asLog()}" }
    false
}

/** [UpgradeRepo.Info.isPro] as a stream for runtime gates; a failed read is free. */
fun UpgradeRepo.proAccess(): Flow<Boolean> = upgradeInfo
    .map { it.isPro }
    .catch { e ->
        log(TAG, WARN) { "proAccess() failed, denying: ${e.asLog()}" }
        emit(false)
    }
    .distinctUntilChanged()

/**
 * Maps [UpgradeRepo.upgradeInfo] to a [ProState] stream for the widgets and their config screens:
 * - Pro, grace included: [ProState.Unlocked].
 * - No answer yet (GPlay cold start): [ProState.Checking], a loading state.
 * - Any settled answer that isn't Pro, failed lookups included: [ProState.Locked].
 * - The stream itself failing: [ProState.Error], so a config screen can offer a retry.
 */
fun UpgradeRepo.proState(): Flow<ProState> = upgradeInfo
    .map { info ->
        when {
            info.isPro -> ProState.Unlocked
            !info.isSettled -> ProState.Checking
            else -> ProState.Locked
        }
    }
    .onStart { emit(ProState.Checking) }
    .catch { emit(ProState.Error(it)) }
