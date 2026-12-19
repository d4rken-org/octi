package eu.darken.octi.common.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.darken.octi.common.compose.Preview2
import eu.darken.octi.common.compose.PreviewWrapper
import kotlin.math.roundToInt

@Composable
fun SettingsBaseItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    iconTinted: Boolean = true,
    iconSize: Dp = 24.dp,
    subtitle: String? = null,
    disabledReason: String? = null,
    value: String? = null,
    valueStyle: TextStyle? = null,
    showValueArrow: Boolean = true,
    enabled: Boolean = true,
    requiresUpgrade: Boolean = false,
    checked: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
) {
    require(checked == null || onLongClick == null) { "A toggleable row can't have a long-press action" }

    // A Pro-locked row opens the upgrade, so it is announced as a button.
    val role = Role.Button.takeIf { requiresUpgrade }
    val interaction = when {
        checked != null -> Modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = { onClick() },
        )

        onLongClick != null -> Modifier.combinedClickable(
            enabled = enabled,
            role = role,
            onClick = onClick,
            onLongClick = onLongClick,
        )

        else -> Modifier.clickable(enabled = enabled, role = role, onClick = onClick)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(interaction)
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        val contentAlpha = if (enabled) 1f else DISABLED_ALPHA
        val hasIcon = icon != null || iconPainter != null
        val tint = if (iconTinted) {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)
        } else {
            Color.Unspecified
        }

        // Icon, badge and trailing content center on the title's FIRST line, not the wrapped block.
        // [0] is that line's center, [1] the badge's half height. Written during the title row's
        // measure and read when the rows align their children in the same pass; not state.
        val lineCenters = remember { IntArray(2) }
        Row {
            val centered = Modifier.alignBy { it.measuredHeight / 2 }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = centered.testTag(SETTINGS_ITEM_ICON_TAG).size(iconSize),
                    tint = tint,
                )
            } else if (iconPainter != null) {
                Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    modifier = centered.testTag(SETTINGS_ITEM_ICON_TAG).size(iconSize),
                    tint = tint,
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = if (hasIcon) 16.dp else 0.dp)
                    .alignBy { if (requiresUpgrade) maxOf(lineCenters[0], lineCenters[1]) else lineCenters[0] },
            ) {
                Text(
                    text = title,
                    // Long German compounds at large font sizes otherwise break at any letter
                    style = MaterialTheme.typography.bodyLarge.copy(hyphens = Hyphens.Auto),
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                    onTextLayout = { lineCenters[0] = ((it.getLineTop(0) + it.getLineBottom(0)) / 2).roundToInt() },
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .alignBy { lineCenters[0] },
                )
                if (requiresUpgrade) {
                    Spacer(Modifier.width(6.dp))
                    UpgradeBadge(
                        modifier = Modifier
                            .alpha(contentAlpha)
                            .alignBy { (it.measuredHeight / 2).also { half -> lineCenters[1] = half } },
                    )
                }
            }

            if (trailingContent != null) {
                Box(modifier = centered.testTag(SETTINGS_ITEM_TRAILING_TAG)) { trailingContent() }
            }
        }

        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        if (disabledReason != null) {
            // Says why the row is disabled, so it stays at full contrast while the rest dims.
            Text(
                text = disabledReason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        if (value != null) {
            val valueColor = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = value,
                    // A valueStyle with its own alignment (paths resolve End per layout direction) wins.
                    style = (valueStyle ?: MaterialTheme.typography.bodyMedium).let {
                        if (it.textAlign == TextAlign.Unspecified) it.copy(textAlign = TextAlign.End) else it
                    },
                    fontWeight = FontWeight.Medium,
                    color = valueColor,
                    modifier = Modifier.weight(1f, fill = false),
                )
                // The arrow promises a picker: a disabled or Pro-locked row opens none.
                if (showValueArrow && enabled && !requiresUpgrade) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        tint = valueColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

private const val DISABLED_ALPHA = 0.38f

const val SETTINGS_ITEM_ICON_TAG = "settings_item_icon"
const val SETTINGS_ITEM_TRAILING_TAG = "settings_item_trailing"

@Preview2
@Composable
private fun SettingsBaseItemPreview() = PreviewWrapper {
    Column {
        SettingsBaseItem(
            title = "Simple Item",
            subtitle = "This is a simple item without icon",
            onClick = {},
        )
        SettingsBaseItem(
            title = "Item with value",
            subtitle = "The selected value sits below the subtitle",
            value = "Adaptive (Single with tab rail)",
            onClick = {},
            icon = Icons.TwoTone.Settings,
        )
        SettingsBaseItem(
            title = "Base Item",
            subtitle = "This is a base settings item",
            onClick = {},
            icon = Icons.TwoTone.Settings,
            trailingContent = {
                Text(
                    text = "Trailing",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            },
        )
        SettingsBaseItem(
            title = "Disabled item",
            subtitle = "Content is dimmed and the value has no arrow",
            disabledReason = "Requires Android 12 or newer.",
            value = "Value",
            enabled = false,
            onClick = {},
            icon = Icons.TwoTone.Settings,
        )
    }
}

@Preview2
@Composable
private fun SettingsBaseItemGatedPreview() = PreviewWrapper {
    SettingsBaseItem(
        title = "Pro-gated item",
        subtitle = "Shows the upgrade badge next to the title",
        value = "System default",
        onClick = {},
        icon = Icons.TwoTone.Settings,
        requiresUpgrade = true,
    )
}
