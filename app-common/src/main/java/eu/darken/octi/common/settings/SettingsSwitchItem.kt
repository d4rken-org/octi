package eu.darken.octi.common.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import eu.darken.octi.common.R
import eu.darken.octi.common.compose.Preview2
import eu.darken.octi.common.compose.PreviewWrapper

/**
 * A non-null [onUpgrade] locks the row while it is enabled: it gets the badge, every tap opens
 * [onUpgrade], and the switch is drawn disabled showing [checked]. A locked row never toggles, so
 * pass the state the feature is in right now, which without Pro is its free default. A row with
 * `enabled = false` shows no badge and keeps its normal inert behavior even with an upgrade action,
 * because upgrading would not make it usable.
 */
@Composable
fun SettingsSwitchItem(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onUpgrade: (() -> Unit)? = null,
) {
    val upgradeAction = onUpgrade?.takeIf { enabled }
    val locked = upgradeAction != null
    // A locked row is a button, so its on/off state is spoken as a state description instead.
    val lockedState = if (checked) R.string.general_state_on_label else R.string.general_state_off_label
    val lockedStateDescription = stringResource(lockedState)

    SettingsBaseItem(
        icon = icon,
        title = title,
        onClick = upgradeAction ?: { onCheckedChange(!checked) },
        modifier = if (locked) modifier.semantics { stateDescription = lockedStateDescription } else modifier,
        subtitle = subtitle,
        enabled = enabled,
        requiresUpgrade = locked,
        // A locked row opens the upgrade, so it must not announce itself as a switch.
        // Pinned by the isToggleable() assertions in SettingsUpgradeBadgeTest.
        checked = checked.takeUnless { locked },
        trailingContent = {
            CompactSwitch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled && !locked,
                modifier = Modifier.padding(start = 16.dp),
            )
        },
    )
}

@Preview2
@Composable
private fun SettingsSwitchItemPreview() = PreviewWrapper {
    Column {
        SettingsSwitchItem(
            icon = Icons.TwoTone.Settings,
            title = "Settings",
            subtitle = "General settings",
            checked = true,
            onCheckedChange = {},
        )
        SettingsSwitchItem(
            icon = Icons.TwoTone.Settings,
            title = "A long setting title that needs a second line",
            subtitle = "The description uses the full row width below the title and the switch",
            checked = false,
            onCheckedChange = {},
        )
    }
}

@Preview2
@Composable
private fun SettingsSwitchItemGatedPreview() = PreviewWrapper {
    Column {
        SettingsSwitchItem(
            icon = Icons.TwoTone.Settings,
            title = "Locked and on",
            subtitle = "A tap opens the upgrade",
            checked = true,
            onCheckedChange = {},
            onUpgrade = {},
        )
        SettingsSwitchItem(
            icon = Icons.TwoTone.Settings,
            title = "Locked and off",
            subtitle = "A tap opens the upgrade",
            checked = false,
            onCheckedChange = {},
            onUpgrade = {},
        )
    }
}
