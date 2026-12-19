package eu.darken.octi.common.settings

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import eu.darken.octi.common.R
import eu.darken.octi.common.compose.PreviewWrapper
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import testhelpers.compose.BaseComposeRobolectricTest
import kotlin.math.absoluteValue

@Config(qualifiers = "w400dp-h800dp")
class SettingsUpgradeBadgeTest : BaseComposeRobolectricTest() {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val badgeDescription = context.getString(R.string.general_upgrade_required_label) + ", " +
        context.getString(R.string.upgrade_badge_label)

    private var clicks = 0
    private var upgrades = 0
    private var toggles = 0

    @Test
    fun `an ungated preference row has no badge and runs its own action`() {
        composeRule.setContent {
            PreviewWrapper {
                SettingsPreferenceItem(
                    icon = Icons.TwoTone.Settings,
                    title = TITLE,
                    subtitle = SUBTITLE,
                    onClick = { clicks++ },
                )
            }
        }

        composeRule.onNodeWithText(badgeDescription).assertDoesNotExist()

        composeRule.onNodeWithText(TITLE).performClick()
        clicks shouldBe 1
        upgrades shouldBe 0
    }

    @Test
    fun `a gated preference row shows the badge and routes to the upgrade`() {
        composeRule.setContent {
            PreviewWrapper {
                SettingsPreferenceItem(
                    icon = Icons.TwoTone.Settings,
                    title = TITLE,
                    subtitle = SUBTITLE,
                    onClick = { clicks++ },
                    onUpgrade = { upgrades++ },
                )
            }
        }

        composeRule.onNodeWithText(badgeDescription).assertIsDisplayed()

        composeRule.onNodeWithText(TITLE).performClick()
        upgrades shouldBe 1
        clicks shouldBe 0
    }

    @Test
    fun `a gated switch row is an upgrade button, not a switch`() {
        composeRule.setContent {
            PreviewWrapper {
                SettingsSwitchItem(
                    icon = Icons.TwoTone.Settings,
                    title = TITLE,
                    subtitle = SUBTITLE,
                    checked = false,
                    onCheckedChange = { toggles++ },
                    onUpgrade = { upgrades++ },
                )
            }
        }

        composeRule.onNode(isToggleable()).assertDoesNotExist()
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        composeRule.onNode(button and hasText(TITLE) and hasText(badgeDescription)).assertExists()

        composeRule.onNodeWithText(TITLE).performClick()
        upgrades shouldBe 1
        toggles shouldBe 0
    }

    @Test
    fun `a gated switch row that is on is still only an upgrade button`() {
        val changes = mutableListOf<Boolean>()
        composeRule.setContent {
            PreviewWrapper {
                SettingsSwitchItem(
                    icon = Icons.TwoTone.Settings,
                    title = TITLE,
                    subtitle = SUBTITLE,
                    checked = true,
                    onCheckedChange = { changes += it },
                    onUpgrade = { upgrades++ },
                )
            }
        }

        composeRule.onNode(isToggleable()).assertDoesNotExist()
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        composeRule.onNode(button and hasText(TITLE)).performClick()
        upgrades shouldBe 1
        changes.shouldBeEmpty()
    }

    @Test
    fun `a gated switch row announces the state it is in`() {
        val on = context.getString(R.string.general_state_on_label)
        val off = context.getString(R.string.general_state_off_label)
        composeRule.setContent {
            PreviewWrapper {
                Column {
                    SettingsSwitchItem(
                        icon = Icons.TwoTone.Settings,
                        title = "On row",
                        subtitle = null,
                        checked = true,
                        onCheckedChange = {},
                        onUpgrade = {},
                    )
                    SettingsSwitchItem(
                        icon = Icons.TwoTone.Settings,
                        title = "Off row",
                        subtitle = null,
                        checked = false,
                        onCheckedChange = {},
                        onUpgrade = {},
                    )
                }
            }
        }

        composeRule.onNode(hasText("On row") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, on))
            .assertExists()
        composeRule.onNode(hasText("Off row") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, off))
            .assertExists()
    }

    @Test
    fun `a locked row reads title, badge, description in order`() {
        composeRule.setContent {
            PreviewWrapper {
                Column {
                    SettingsSwitchItem(
                        icon = Icons.TwoTone.Settings,
                        title = TITLE,
                        subtitle = SUBTITLE,
                        checked = false,
                        onCheckedChange = {},
                        onUpgrade = {},
                    )
                    SettingsPreferenceItem(
                        icon = Icons.TwoTone.Settings,
                        title = TITLE2,
                        subtitle = SUBTITLE,
                        onClick = {},
                        onUpgrade = {},
                    )
                }
            }
        }

        fun spokenTexts(title: String) = composeRule.onNode(hasText(title) and hasText(badgeDescription))
            .fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }

        spokenTexts(TITLE) shouldBe listOf(TITLE, badgeDescription, SUBTITLE)
        spokenTexts(TITLE2) shouldBe listOf(TITLE2, badgeDescription, SUBTITLE)
    }

    @Test
    fun `an ungated switch row keeps its toggle`() {
        composeRule.setContent {
            PreviewWrapper {
                SettingsSwitchItem(
                    icon = Icons.TwoTone.Settings,
                    title = TITLE,
                    subtitle = SUBTITLE,
                    checked = false,
                    onCheckedChange = { toggles++ },
                )
            }
        }

        composeRule.onNodeWithText(badgeDescription).assertDoesNotExist()

        composeRule.onNode(isToggleable()).assertIsEnabled()
        composeRule.onNode(isToggleable()).performClick()
        toggles shouldBe 1
    }

    @Test
    fun `a disabled preference row drops the badge and the upgrade route`() {
        composeRule.setContent {
            PreviewWrapper {
                SettingsPreferenceItem(
                    icon = Icons.TwoTone.Settings,
                    title = TITLE,
                    subtitle = SUBTITLE,
                    enabled = false,
                    onClick = { clicks++ },
                    onUpgrade = { upgrades++ },
                )
            }
        }

        composeRule.onNodeWithText(badgeDescription).assertDoesNotExist()

        composeRule.onNodeWithText(TITLE).performClick()
        upgrades shouldBe 0
        clicks shouldBe 0
    }

    @Test
    fun `a disabled switch row drops the badge and the upgrade route`() {
        composeRule.setContent {
            PreviewWrapper {
                SettingsSwitchItem(
                    icon = Icons.TwoTone.Settings,
                    title = TITLE,
                    subtitle = SUBTITLE,
                    checked = false,
                    enabled = false,
                    onCheckedChange = { toggles++ },
                    onUpgrade = { upgrades++ },
                )
            }
        }

        composeRule.onNodeWithText(badgeDescription).assertDoesNotExist()

        composeRule.onNodeWithText(TITLE).performClick()
        upgrades shouldBe 0
        toggles shouldBe 0
    }

    private fun renderGatedAtFontScale(fontScale: Float) {
        composeRule.setContent {
            PreviewWrapper {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    SettingsPreferenceItem(
                        icon = Icons.TwoTone.Settings,
                        title = TITLE,
                        subtitle = SUBTITLE,
                        onClick = { clicks++ },
                        onUpgrade = { upgrades++ },
                    )
                }
            }
        }
    }

    private fun badgeBounds() =
        composeRule.onNodeWithText(badgeDescription, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `just below large text the badge is a chip`() {
        renderGatedAtFontScale(1.49f)

        val badge = badgeBounds()
        badge.width shouldBeGreaterThan badge.height * 1.5f
        composeRule.onNode(hasText(TITLE) and hasText(badgeDescription)).assertExists()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `at large text the badge is only the star and announces the same`() {
        renderGatedAtFontScale(1.5f)

        val badge = badgeBounds()
        (badge.width - badge.height).value.absoluteValue shouldBeLessThan 1f
        composeRule.onNode(hasText(TITLE) and hasText(badgeDescription)).assertExists()

        composeRule.onNodeWithText(TITLE).performClick()
        upgrades shouldBe 1
        clicks shouldBe 0
    }

    companion object {
        private const val TITLE = "Row title"
        private const val TITLE2 = "Second row title"
        private const val SUBTITLE = "Row subtitle"
    }
}
