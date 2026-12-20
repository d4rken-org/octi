package eu.darken.octi.common.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Timer
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import eu.darken.octi.common.compose.Preview2
import eu.darken.octi.common.compose.PreviewWrapper

@Composable
fun SettingsSliderItem(
    icon: ImageVector,
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    valueLabel: ((Float) -> String)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    onValueLabelClick: (() -> Unit)? = null,
) {
    val label = valueLabel?.invoke(value)
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsBaseItem(
            icon = icon,
            title = title,
            subtitle = subtitle,
            value = label,
            showValueArrow = false,
            onClick = onValueLabelClick ?: {},
            enabled = enabled,
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 56.dp)
                .padding(bottom = 8.dp)
                // Speak the value as shown ("1h"), not the raw slider position ("2.0").
                .then(if (label != null) Modifier.semantics { stateDescription = label } else Modifier),
        )
    }
}

@Preview2
@Composable
private fun SettingsSliderItemPreview() = PreviewWrapper {
    SettingsSliderItem(
        icon = Icons.TwoTone.Timer,
        title = "Interval",
        subtitle = "Synchronization interval",
        value = 60f,
        onValueChange = {},
        valueRange = 15f..1440f,
        valueLabel = { "${it.toInt()} min" },
    )
}
