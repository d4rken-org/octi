package eu.darken.octi.common.upgrade

/**
 * Resolved Octi Pro entitlement state for widget gating. See [proState] for the mapping.
 */
sealed interface ProState {
    data object Checking : ProState
    data object Unlocked : ProState
    data object Locked : ProState
    data class Error(val cause: Throwable) : ProState
}
