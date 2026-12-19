package eu.darken.octi.main.core

import eu.darken.octi.common.datastore.DataStoreValue
import eu.darken.octi.common.theming.ThemeColor
import eu.darken.octi.common.theming.ThemeMode
import eu.darken.octi.common.theming.ThemeState
import eu.darken.octi.common.theming.ThemeStyle
import eu.darken.octi.common.upgrade.UpgradeRepo
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class AppThemeTest : BaseTest() {

    private val stored = ThemeState(
        mode = ThemeMode.DARK,
        style = ThemeStyle.MATERIAL_YOU,
        color = ThemeColor.BLUE,
    )

    @Test
    fun `with Pro the stored theme applies`() {
        effectiveTheme(stored, isPro = true) shouldBe stored
    }

    @Test
    fun `without Pro the default theme applies`() {
        effectiveTheme(stored, isPro = false) shouldBe ThemeState()
    }

    private fun <T> value(stored: T): DataStoreValue<T> = mockk { every { flow } returns MutableStateFlow(stored) }

    private val generalSettings = mockk<GeneralSettings> {
        val mode = value(stored.mode)
        val style = value(stored.style)
        val color = value(stored.color)
        every { themeMode } returns mode
        every { themeStyle } returns style
        every { themeColor } returns color
        every { themeState } returns combine(mode.flow, style.flow, color.flow) { m, s, c -> ThemeState(m, s, c) }
    }

    private fun info(pro: Boolean): UpgradeRepo.Info = mockk { every { isPro } returns pro }

    private fun repoOf(upgradeInfo: MutableSharedFlow<UpgradeRepo.Info>) =
        mockk<UpgradeRepo> { every { this@mockk.upgradeInfo } returns upgradeInfo }

    @Test
    fun `an owner's first activity already gets the stored theme`() = runTest {
        val upgradeInfo = MutableSharedFlow<UpgradeRepo.Info>(replay = 1).apply { tryEmit(info(pro = true)) }

        AppTheme(backgroundScope, generalSettings, repoOf(upgradeInfo)).current shouldBe stored
    }

    @Test
    fun `without an answer the app starts free, then follows Pro`() = runTest {
        val upgradeInfo = MutableSharedFlow<UpgradeRepo.Info>(replay = 1)
        val appTheme = AppTheme(backgroundScope, generalSettings, repoOf(upgradeInfo))

        appTheme.current shouldBe ThemeState()

        upgradeInfo.emit(info(pro = true))
        runCurrent()
        appTheme.current shouldBe stored

        upgradeInfo.emit(info(pro = false))
        runCurrent()
        appTheme.current shouldBe ThemeState()
    }
}
