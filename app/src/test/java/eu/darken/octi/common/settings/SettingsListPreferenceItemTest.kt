package eu.darken.octi.common.settings

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import eu.darken.octi.common.R
import eu.darken.octi.common.compose.PreviewWrapper
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.robolectric.annotation.Config
import testhelpers.compose.BaseComposeRobolectricTest

@Config(qualifiers = "w400dp-h800dp")
class SettingsListPreferenceItemTest : BaseComposeRobolectricTest() {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val badgeDescription = context.getString(R.string.general_upgrade_required_label) + ", " +
        context.getString(R.string.upgrade_badge_label)
    private var upgrades = 0
    private val selected = mutableListOf<String>()

    private fun render(requiresUpgrade: Boolean, enabled: Boolean = true) {
        composeRule.setContent {
            PreviewWrapper {
                SettingsListPreferenceItem(
                    icon = Icons.TwoTone.Settings,
                    title = TITLE,
                    entries = listOf(CURRENT, OTHER),
                    selectedEntry = CURRENT,
                    onEntrySelected = { selected += it },
                    entryLabel = { it },
                    enabled = enabled,
                    requiresUpgrade = requiresUpgrade,
                    onUpgradeClick = { upgrades++ },
                )
            }
        }
    }

    @Test
    fun `a locked list row opens the upgrade, not the picker`() {
        render(requiresUpgrade = true)
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        composeRule.onNode(button and hasText(TITLE) and hasText(badgeDescription) and hasText(CURRENT))
            .performClick()
        composeRule.onNode(isDialog()).assertDoesNotExist()
        upgrades shouldBe 1
    }

    @Test
    fun `an unlocked list row opens the picker`() {
        render(requiresUpgrade = false)
        composeRule.onNodeWithText(TITLE).performClick()
        composeRule.onNodeWithText(OTHER).performClick()
        selected shouldBe listOf(OTHER)
        upgrades shouldBe 0
    }

    @Test
    fun `a disabled list row drops the badge and the upgrade route`() {
        render(requiresUpgrade = true, enabled = false)
        composeRule.onNodeWithText(badgeDescription).assertDoesNotExist()
        composeRule.onNodeWithText(TITLE).performClick()
        composeRule.onNode(isDialog()).assertDoesNotExist()
        upgrades shouldBe 0
    }

    companion object {
        private const val TITLE = "Theme mode"
        private const val CURRENT = "System"
        private const val OTHER = "Dark"
    }
}
