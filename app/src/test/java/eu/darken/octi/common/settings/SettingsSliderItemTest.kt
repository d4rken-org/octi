package eu.darken.octi.common.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Timer
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import eu.darken.octi.common.compose.PreviewWrapper
import org.junit.Test
import org.robolectric.annotation.Config
import testhelpers.compose.BaseComposeRobolectricTest

@Config(qualifiers = "w400dp-h800dp")
class SettingsSliderItemTest : BaseComposeRobolectricTest() {

    private val slider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

    private fun render(valueLabel: ((Float) -> String)?) {
        composeRule.setContent {
            PreviewWrapper {
                SettingsSliderItem(
                    icon = Icons.TwoTone.Timer,
                    title = "Sync interval",
                    value = 2f,
                    onValueChange = {},
                    valueRange = 0f..4f,
                    steps = 3,
                    valueLabel = valueLabel,
                )
            }
        }
    }

    @Test
    fun `the slider speaks the value as shown`() {
        render(valueLabel = { listOf("15m", "30m", "1h", "2h", "4h")[it.toInt()] })

        composeRule.onNode(slider and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1h"))
            .assertExists()
    }
}
