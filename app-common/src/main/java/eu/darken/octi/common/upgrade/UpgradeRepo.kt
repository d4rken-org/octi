package eu.darken.octi.common.upgrade

import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

interface UpgradeRepo {
    val storeSite: String
    val upgradeSite: String
    val betaSite: String

    val upgradeInfo: Flow<Info>

    suspend fun refresh()

    interface Info {
        val type: Type

        /** The entitlement every gate uses, grace included: each implementation applies the whole rule. */
        val isPro: Boolean

        /**
         * Whether this Info reflects a real entitlement lookup (or a definitive can't-reach-Play
         * outcome). Settledness rides each emission instead of a parallel flow, so it can never
         * be observed out of step with the ownership data it describes. On GPlay the seed emitted
         * before the first billing result after process start is unsettled (and reports non-Pro
         * unless grace applies); FOSS reads a local cache and is settled from the first
         * emission.
         */
        val isSettled: Boolean

        val upgradedAt: Instant?

        val error: Throwable?
    }

    enum class Type {
        GPLAY,
        FOSS
    }
}
