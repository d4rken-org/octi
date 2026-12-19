package eu.darken.octi.common.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Language
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import eu.darken.octi.common.compose.Preview2
import eu.darken.octi.common.compose.PreviewWrapper

/**
 * A non-null [onUpgrade] gates the row while it is enabled: it gets the badge and every tap goes
 * to [onUpgrade] instead of [onClick]. A row with `enabled = false` shows no badge and keeps its
 * normal inert behavior even with an upgrade action, because upgrading would not make it usable.
 */
@Composable
fun SettingsPreferenceItem(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    disabledReason: String? = null,
    value: String? = null,
    showValueArrow: Boolean = true,
    enabled: Boolean = true,
    onUpgrade: (() -> Unit)? = null,
) {
    val upgradeAction = onUpgrade?.takeIf { enabled }

    SettingsBaseItem(
        icon = icon,
        title = title,
        onClick = upgradeAction ?: onClick,
        modifier = modifier,
        subtitle = subtitle,
        disabledReason = disabledReason,
        value = value,
        showValueArrow = showValueArrow,
        enabled = enabled,
        requiresUpgrade = upgradeAction != null,
    )
}

@Preview2
@Composable
private fun SettingsPreferenceItemPreview() = PreviewWrapper {
    SettingsPreferenceItem(
        icon = Icons.TwoTone.Language,
        title = "Language",
        subtitle = "Select your preferred language",
        value = "English",
        onClick = {},
    )
}

@Preview2
@Composable
private fun SettingsPreferenceItemMinimalPreview() = PreviewWrapper {
    SettingsPreferenceItem(
        icon = Icons.TwoTone.Language,
        title = "Language",
        onClick = {},
    )
}

@Preview2
@Composable
private fun SettingsPreferenceItemDisabledPreview() = PreviewWrapper {
    SettingsPreferenceItem(
        icon = Icons.TwoTone.Language,
        title = "Language",
        subtitle = "Select your preferred language",
        value = "English",
        onClick = {},
        enabled = false,
    )
}
