package eu.darken.octi.modules.apps.core

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class AppsInfoSourceInstallerGateTest : BaseTest() {

    @Test
    fun `installer info follows the stored choice only with Pro`() = runTest {
        val stored = MutableStateFlow(true)
        val isPro = MutableStateFlow(false)
        val enabled = AppsInfoSource.installerInfoEnabled(stored, isPro)

        enabled.first() shouldBe false

        isPro.value = true
        enabled.first() shouldBe true

        stored.value = false
        enabled.first() shouldBe false
    }
}
