package eu.darken.octi.common.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import eu.darken.octi.common.compose.PreviewWrapper
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.robolectric.annotation.Config
import testhelpers.compose.BaseComposeRobolectricTest
import kotlin.math.abs

@Config(qualifiers = "w320dp-h640dp")
class SettingsValueLayoutTest : BaseComposeRobolectricTest() {

    // showValueArrow is only passed when set, so the default case exercises the production default.
    private fun render(
        enabled: Boolean = true,
        showValueArrow: Boolean? = null,
        onUpgrade: (() -> Unit)? = null,
    ) {
        composeRule.setContent {
            PreviewWrapper {
                if (showValueArrow == null) {
                    SettingsPreferenceItem(
                        icon = Icons.TwoTone.Settings,
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        onClick = {},
                        modifier = Modifier.testTag(ROW),
                        enabled = enabled,
                        onUpgrade = onUpgrade,
                    )
                } else {
                    SettingsPreferenceItem(
                        icon = Icons.TwoTone.Settings,
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        onClick = {},
                        modifier = Modifier.testTag(ROW),
                        showValueArrow = showValueArrow,
                        enabled = enabled,
                        onUpgrade = onUpgrade,
                    )
                }
            }
        }
    }

    // The arrow has no semantics node, so its presence shows as the value's end edge.
    private fun assertValueEndsAt(arrow: Boolean) {
        val row = composeRule.onNodeWithTag(ROW, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val value = composeRule.onNodeWithText(VALUE, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val contentEnd = row.right - 16.dp
        val expected = if (arrow) contentEnd - 20.dp else contentEnd
        (value.right - expected).abs() shouldBeLessThan 1.dp
    }

    private fun Dp.abs(): Dp = abs(value).dp

    @Test
    fun `the value sits below the full-width subtitle`() {
        render()

        val title = composeRule.onNodeWithText(TITLE, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val subtitle = composeRule.onNodeWithText(SUBTITLE, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val value = composeRule.onNodeWithText(VALUE, useUnmergedTree = true).getUnclippedBoundsInRoot()

        subtitle.left shouldBeLessThan title.left
        value.top shouldBeGreaterThanOrEqualTo subtitle.bottom
    }

    @Test
    fun `the value ends just before the arrow`() {
        render()
        assertValueEndsAt(arrow = true)
    }

    @Test
    fun `a row without an arrow ends the value at the content edge`() {
        render(showValueArrow = false)
        assertValueEndsAt(arrow = false)
    }

    @Test
    fun `a disabled row drops the arrow`() {
        render(enabled = false)
        assertValueEndsAt(arrow = false)
    }

    @Test
    fun `a gated row drops the arrow`() {
        render(onUpgrade = {})
        assertValueEndsAt(arrow = false)
    }

    @Test
    fun `a plain value is end aligned`() {
        render()
        val style = valueStyle(VALUE)
        style.textAlign shouldBe TextAlign.End
        style.fontWeight shouldBe FontWeight.Medium
    }

    @Test
    fun `an rtl layout puts the value at the start edge, after its arrow`() {
        composeRule.setContent {
            PreviewWrapper {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsPreferenceItem(
                        icon = Icons.TwoTone.Settings,
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        onClick = {},
                        modifier = Modifier.testTag(ROW),
                    )
                }
            }
        }

        val row = composeRule.onNodeWithTag(ROW, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val value = composeRule.onNodeWithText(VALUE, useUnmergedTree = true).getUnclippedBoundsInRoot()
        (value.left - (row.left + 16.dp + 20.dp)).abs() shouldBeLessThan 1.dp
    }

    @Test
    fun `a disabled row dims its description but not the reason it is disabled`() {
        composeRule.setContent {
            PreviewWrapper {
                SettingsPreferenceItem(
                    icon = Icons.TwoTone.Settings,
                    title = TITLE,
                    subtitle = SUBTITLE,
                    disabledReason = REASON,
                    value = VALUE,
                    enabled = false,
                    onClick = {},
                )
            }
        }

        valueStyle(SUBTITLE).color.alpha shouldBeLessThan 0.5f
        valueStyle(REASON).color.alpha shouldBe 1f
    }

    private fun valueStyle(text: String): TextStyle {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action!!
            .invoke(results)
        return results.single().layoutInput.style
    }

    companion object {
        private const val ROW = "row"
        private const val TITLE = "Portrait layout mode"
        private const val SUBTITLE = "Choose tab layout in portrait orientation."
        private const val VALUE = "Adaptive (Single with tab rail)"
        private const val PATH = "/storage/emulated/0/Download/Telegram/Documents"
        private const val REASON = "Requires Android 12 or newer."
    }
}
