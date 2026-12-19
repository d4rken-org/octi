package eu.darken.octi.common.upgrade

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import kotlin.time.Instant
import kotlinx.coroutines.launch

class UpgradeRepoExtensionsTest : BaseTest() {

    private class FakeInfo(
        override val isPro: Boolean,
        override val isSettled: Boolean,
        override val error: Throwable? = null,
    ) : UpgradeRepo.Info {
        override val type: UpgradeRepo.Type = UpgradeRepo.Type.FOSS
        override val upgradedAt: Instant? = null
    }

    private class FakeRepo(
        pro: Boolean,
        settled: Boolean,
        error: Throwable? = null,
    ) : UpgradeRepo {
        // Settledness rides the Info itself — a single flow, like the production repos.
        val infoFlow = MutableStateFlow<UpgradeRepo.Info>(FakeInfo(pro, settled, error))

        override val storeSite: String = ""
        override val upgradeSite: String = ""
        override val betaSite: String = ""
        override val upgradeInfo: Flow<UpgradeRepo.Info> = infoFlow
        override suspend fun refresh() = Unit

        fun settle(pro: Boolean, error: Throwable? = null) {
            infoFlow.value = FakeInfo(pro, isSettled = true, error = error)
        }
    }

    @Test
    fun `isHardLocked is true for every settled non-pro state`() {
        // Pro, grace included, is never a lock.
        FakeInfo(isPro = true, isSettled = true).isHardLocked() shouldBe false
        // Cold-start seed (not yet settled) is "checking", not locked.
        FakeInfo(isPro = false, isSettled = false).isHardLocked() shouldBe false
        // A failed lookup without grace is free, like a confirmed "no purchase".
        FakeInfo(isPro = false, isSettled = true, error = IllegalStateException("boom")).isHardLocked() shouldBe true
        FakeInfo(isPro = false, isSettled = true).isHardLocked() shouldBe true
    }

    @Test
    fun `pro user resolves true without waiting`() = runTest {
        val repo = FakeRepo(pro = true, settled = false)
        repo.hasProAccess() shouldBe true
        currentTime shouldBe 0
    }

    @Test
    fun `settled non-pro resolves false without waiting`() = runTest {
        // A free user's tap routes to the upgrade screen immediately.
        val repo = FakeRepo(pro = false, settled = true)
        repo.hasProAccess() shouldBe false
        currentTime shouldBe 0
    }

    @Test
    fun `unsettled billing waits and honors the late pro result`() = runTest {
        // GPlay cold start: upgradeInfo reports non-Pro until the first billing result. A paying
        // user must not be bounced to the upgrade screen by that race.
        val repo = FakeRepo(pro = false, settled = false)

        launch {
            advanceTimeBy(500)
            repo.settle(pro = true)
        }

        repo.hasProAccess() shouldBe true
    }

    @Test
    fun `unsettled billing waits and honors the late non-pro result`() = runTest {
        val repo = FakeRepo(pro = false, settled = false)

        launch {
            advanceTimeBy(500)
            repo.settle(pro = false)
        }

        repo.hasProAccess() shouldBe false
    }

    @Test
    fun `the settle decision reads ownership off the settling Info itself`() = runTest {
        // The old two-step (wait on isSettled, re-read upgradeInfo) could pair the settle signal
        // with a stale replay. Now the Info that satisfies the settled-wait IS the decision.
        val repo = FakeRepo(pro = false, settled = false)

        launch {
            advanceTimeBy(500)
            repo.infoFlow.value = FakeInfo(isPro = true, isSettled = true)
        }

        repo.hasProAccess() shouldBe true
    }

    @Test
    fun `billing that never settles falls back to non-pro after the timeout`() = runTest {
        val repo = FakeRepo(pro = false, settled = false)
        repo.hasProAccess() shouldBe false
        currentTime shouldBe 3_000
    }

    @Test
    fun `a repo that never answers is free once the timeout ends`() = runTest {
        val silent = object : UpgradeRepo {
            override val storeSite: String = ""
            override val upgradeSite: String = ""
            override val betaSite: String = ""
            override val upgradeInfo: Flow<UpgradeRepo.Info> = flow { awaitCancellation() }
            override suspend fun refresh() = Unit
        }
        silent.hasProAccess() shouldBe false
        currentTime shouldBe 3_000
    }

    @Test
    fun `a settled error without grace is free`() = runTest {
        val repo = FakeRepo(pro = false, settled = true, error = IllegalStateException("Play down"))
        repo.hasProAccess() shouldBe false
        currentTime shouldBe 0
    }

    @Test
    fun `a settled error inside grace stays pro`() = runTest {
        // The repo decides grace; an error riding along doesn't revoke it.
        val repo = FakeRepo(pro = true, settled = true, error = IllegalStateException("Play down"))
        repo.hasProAccess() shouldBe true
    }

    @Test
    fun `cancellation during the settle wait propagates instead of being decided`() = runTest {
        // A destroyed caller (ViewModel gone mid-wait) must not continue down the Pro path.
        val repo = FakeRepo(pro = false, settled = false)

        val gate = async { repo.hasProAccess() }
        runCurrent()
        gate.cancel()

        shouldThrow<CancellationException> { gate.await() }
    }

    @Test
    fun `a failing read is free`() = runTest {
        val repo = object : UpgradeRepo {
            override val storeSite: String = ""
            override val upgradeSite: String = ""
            override val betaSite: String = ""
            override val upgradeInfo: Flow<UpgradeRepo.Info> get() = throw IllegalStateException("billing exploded")
            override suspend fun refresh() = Unit
        }
        repo.hasProAccess() shouldBe false
    }

    @Test
    fun `proAccess follows isPro and treats a failing read as free`() = runTest {
        val repo = FakeRepo(pro = false, settled = false)
        repo.proAccess().first() shouldBe false
        repo.settle(pro = true)
        repo.proAccess().first() shouldBe true

        val broken = object : UpgradeRepo {
            override val storeSite: String = ""
            override val upgradeSite: String = ""
            override val betaSite: String = ""
            override val upgradeInfo: Flow<UpgradeRepo.Info> = flow { throw IllegalStateException("billing exploded") }
            override suspend fun refresh() = Unit
        }
        broken.proAccess().first() shouldBe false
    }
}
