package eu.darken.octi.common.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import eu.darken.octi.common.compose.PreviewWrapper
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.robolectric.annotation.Config
import testhelpers.compose.BaseComposeRobolectricTest

@Config(qualifiers = "w400dp-h800dp")
class CompactSwitchTest : BaseComposeRobolectricTest() {

    private val changes = mutableListOf<Boolean>()

    private fun setContent(onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) {
        composeRule.setContent {
            PreviewWrapper {
                CompactSwitch(checked = false, onCheckedChange = onCheckedChange, enabled = enabled)
            }
        }
    }

    @Test
    fun `a standalone switch is one switch target of at least 48dp`() {
        setContent(onCheckedChange = { changes += it })

        val switchRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        val node = composeRule.onNode(isToggleable() and switchRole).assertIsOff()
        val bounds = node.getUnclippedBoundsInRoot()
        bounds.width shouldBeGreaterThanOrEqualTo 48.dp
        bounds.height shouldBeGreaterThanOrEqualTo 48.dp

        node.performClick()
        composeRule.runOnIdle { changes shouldBe listOf(true) }
    }

    @Test
    fun `a disabled standalone switch ignores taps`() {
        setContent(onCheckedChange = { changes += it }, enabled = false)

        composeRule.onNode(isToggleable()).assertIsNotEnabled().performTouchInput { click() }
        composeRule.runOnIdle { changes.shouldBeEmpty() }
    }

    @Test
    fun `a passive switch leaves the toggle to its parent`() {
        setContent(onCheckedChange = null)

        composeRule.onAllNodes(isToggleable()).assertCountEquals(0)
    }
}
