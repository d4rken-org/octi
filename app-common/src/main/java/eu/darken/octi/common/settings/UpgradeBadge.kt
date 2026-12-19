package eu.darken.octi.common.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Stars
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.sp
import eu.darken.octi.common.R
import eu.darken.octi.common.compose.Preview2
import eu.darken.octi.common.compose.PreviewWrapper

/**
 * Marks a feature that needs an upgrade: a tonal "PRO"/"FOSS" chip, or only the star from
 * [ICON_ONLY_FONT_SCALE] on so a large title keeps its room. Both forms announce
 * "Requires upgrade, [label]". Sizes are in sp so the chip grows
 * with the text. Pure presentation, taps belong to the host.
 *
 * [label] exists so previews can show both flavor values, production callers use the default.
 */
@Composable
fun UpgradeBadge(
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.upgrade_badge_label),
) {
    val density = LocalDensity.current
    val description = "${stringResource(R.string.general_upgrade_required_label)}, $label"
    // Text, not a content description, so a merged settings row keeps its own text in reading order.
    // Pinned by `a locked row reads title, badge, description in order` in SettingsUpgradeBadgeTest.
    val announced = modifier.clearAndSetSemantics { text = AnnotatedString(description) }
    if (density.fontScale >= ICON_ONLY_FONT_SCALE) {
        Icon(
            imageVector = Icons.TwoTone.Stars,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = announced.size(with(density) { 18.sp.toDp() }),
        )
        return
    }

    with(density) {
        Row(
            modifier = announced
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                .padding(start = 3.sp.toDp(), top = 2.sp.toDp(), end = 7.sp.toDp(), bottom = 2.sp.toDp()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.TwoTone.Stars,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.sp.toDp()),
            )
            Spacer(Modifier.width(3.sp.toDp()))
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

private const val ICON_ONLY_FONT_SCALE = 1.5f

@Preview2
@Composable
private fun UpgradeBadgePreview() = PreviewWrapper {
    UpgradeBadge()
}

@Preview2
@Composable
private fun UpgradeBadgeFossPreview() = PreviewWrapper {
    UpgradeBadge(label = "FOSS")
}

@Preview(showBackground = true, name = "Large font", fontScale = 1.5f)
@Composable
private fun UpgradeBadgeLargeFontPreview() = PreviewWrapper {
    UpgradeBadge()
}
