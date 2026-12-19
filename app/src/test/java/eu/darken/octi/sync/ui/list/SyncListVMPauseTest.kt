package eu.darken.octi.sync.ui.list

import androidx.lifecycle.SavedStateHandle
import eu.darken.octi.common.sync.ConnectorType
import eu.darken.octi.common.upgrade.UpgradeRepo
import eu.darken.octi.sync.core.ConnectorId
import eu.darken.octi.sync.core.ConnectorPauseReason
import eu.darken.octi.sync.core.SyncConnector
import eu.darken.octi.sync.core.SyncManager
import eu.darken.octi.sync.core.SyncSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.coroutine.TestDispatcherProvider
import testhelpers.coroutine.runTest2
import kotlin.time.Instant

class SyncListVMPauseTest : BaseTest() {

    private val connectorId = ConnectorId(ConnectorType.GDRIVE, "default", "alice@example.com")
    private val syncManager = mockk<SyncManager>(relaxed = true).apply {
        every { allConnectors } returns MutableStateFlow(listOf(mockk<SyncConnector>(relaxed = true)))
    }
    private val syncSettings = mockk<SyncSettings>(relaxed = true)

    private fun upgradeRepo(isPro: Boolean): UpgradeRepo = mockk<UpgradeRepo>(relaxed = true).apply {
        val info = object : UpgradeRepo.Info {
            override val type = UpgradeRepo.Type.FOSS
            override val isPro = isPro
            override val isSettled = true
            override val upgradedAt: Instant? = null
            override val error: Throwable? = null
        }
        every { upgradeInfo } returns MutableStateFlow(info)
    }

    private fun kotlinx.coroutines.test.TestScope.makeVM(isPro: Boolean) = SyncListVM(
        handle = SavedStateHandle(),
        dispatcherProvider = TestDispatcherProvider(UnconfinedTestDispatcher(testScheduler)),
        appScope = CoroutineScope(SupervisorJob()),
        syncManager = syncManager,
        syncSettings = syncSettings,
        upgradeRepo = upgradeRepo(isPro),
        connectorOverviewProvider = mockk<ConnectorOverviewProvider>().apply {
            every { cards } returns flowOf(emptyList())
        },
    )

    @Test
    fun `a free user can resume a paused connector`() = runTest2 {
        coEvery { syncSettings.pauseReason(connectorId) } returns ConnectorPauseReason.Manual

        makeVM(isPro = false).togglePause(connectorId)

        coVerify(exactly = 1) { syncManager.togglePause(connectorId, paused = false) }
    }

    @Test
    fun `a free user can't pause a connector`() = runTest2 {
        coEvery { syncSettings.pauseReason(connectorId) } returns null

        makeVM(isPro = false).togglePause(connectorId)

        coVerify(exactly = 0) { syncManager.togglePause(any(), any()) }
    }

    @Test
    fun `a Pro user can pause a connector`() = runTest2 {
        coEvery { syncSettings.pauseReason(connectorId) } returns null

        makeVM(isPro = true).togglePause(connectorId)

        coVerify(exactly = 1) { syncManager.togglePause(connectorId, paused = true) }
    }
}
