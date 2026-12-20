package eu.darken.octi.modules.clipboard.ui.widget

import android.text.format.DateUtils
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontStyle
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import eu.darken.octi.common.widget.WidgetTheme
import eu.darken.octi.common.widget.widgetCornerRadius
import eu.darken.octi.module.core.BaseModuleRepo
import eu.darken.octi.module.core.ModuleData
import eu.darken.octi.module.core.ModuleRepo
import eu.darken.octi.modules.clipboard.ClipboardInfo
import eu.darken.octi.modules.clipboard.R
import eu.darken.octi.modules.meta.core.MetaInfo
import eu.darken.octi.sync.core.StalenessUtil
import eu.darken.octi.sync.core.disambiguateDeviceLabels
import eu.darken.octi.common.R as CommonR

internal object ClipboardWidgetSizing {
    val ROW_HEIGHT = 28.dp
    val ROW_SPACER = 2.dp
    val SELF_SECTION_SPACER = 2.dp
    val OUTER_PADDING = 8.dp
    const val MAX_REMOTE_SLOTS = 9

    /**
     * Tile corners use a fixed 12dp radius. The 8dp [OUTER_PADDING] pushes the first/last
     * rows past the container's rounded corner region so the inner-vs-outer radius
     * mismatch isn't exposed at the corners. Don't drop padding below 8dp without also
     * adjusting [TILE_CORNER] — at 6dp the gap becomes visible.
     */
    val OUTER_CONTAINER_CORNER = 16.dp
    val TILE_CORNER = 12.dp

    /**
     * Total fixed vertical space outside the scrolling device rows.
     * Must match the composable structure in [ClipboardWidgetContent]:
     * outer padding (top+bottom) + self section spacer + self row height.
     */
    val FIXED_OVERHEAD_DP: Float
        get() = (OUTER_PADDING.value * 2) +
                SELF_SECTION_SPACER.value +
                ROW_HEIGHT.value
    val ROW_SLOT_DP: Float
        get() = ROW_HEIGHT.value + ROW_SPACER.value

    fun maxRemoteRowsForHeight(heightDp: Float): Int {
        if (heightDp <= 0f || !heightDp.isFinite()) return 1
        val rows = ((heightDp - (FIXED_OVERHEAD_DP - ROW_SPACER.value)) / ROW_SLOT_DP)
            .toInt()
            .coerceAtLeast(0)
        return rows.coerceAtMost(MAX_REMOTE_SLOTS)
    }

    fun computeRemoteSlots(totalRemoteCount: Int, maxRemoteRows: Int): VisibleSlots {
        val cappedMaxRemoteRows = maxRemoteRows.coerceAtMost(MAX_REMOTE_SLOTS)
        return when {
            cappedMaxRemoteRows <= 0 || totalRemoteCount <= 0 -> VisibleSlots(0, false)
            totalRemoteCount <= cappedMaxRemoteRows -> VisibleSlots(totalRemoteCount, false)
            cappedMaxRemoteRows == 1 -> VisibleSlots(0, true)
            else -> VisibleSlots(cappedMaxRemoteRows - 1, true)
        }
    }

    data class VisibleSlots(
        val visibleRemoteCount: Int,
        val showOverflow: Boolean,
    )
}

internal data class ClipboardDeviceRow(
    val deviceName: String,
    val lastSeen: CharSequence,
    val clipboardText: String?,
    val hasCopyableContent: Boolean,
    val deviceType: MetaInfo.DeviceType,
    val deviceId: String,
    val isStale: Boolean,
)

private data class SelfClipboardDisplay(
    val deviceId: String?,
    val text: String?,
)

internal data class ClipboardPreview(
    val text: String?,
    val hasCopyableContent: Boolean,
)

internal fun ClipboardInfo.toWidgetPreview(): ClipboardPreview {
    val hasCopyableContent = type == ClipboardInfo.Type.SIMPLE_TEXT && data.size > 0
    val text = if (hasCopyableContent) {
        val full = data.utf8()
        if (full.length > 40) full.take(40) + "\u2026" else full
    } else {
        null
    }
    return ClipboardPreview(text = text, hasCopyableContent = hasCopyableContent)
}

@DrawableRes
internal fun MetaInfo.DeviceType.widgetIconRes(): Int = when (this) {
    MetaInfo.DeviceType.PHONE -> R.drawable.widget_device_phone_24
    MetaInfo.DeviceType.TABLET -> R.drawable.widget_device_tablet_24
    MetaInfo.DeviceType.DESKTOP -> R.drawable.widget_device_desktop_24
    MetaInfo.DeviceType.BROWSER -> R.drawable.widget_device_browser_24
    MetaInfo.DeviceType.SERVER -> R.drawable.widget_device_server_24
    MetaInfo.DeviceType.UNKNOWN -> R.drawable.widget_device_unknown_24
}

@Composable
fun ClipboardWidgetContent(
    metaState: ModuleRepo.State<*>?,
    clipboardState: ModuleRepo.State<*>?,
    themeColors: WidgetTheme.Colors?,
    maxRows: Int,
    allowedDeviceIds: Set<String>? = null,
) {
    val self = extractSelf(clipboardState)
    val allDevices = buildDeviceRows(metaState, clipboardState, self?.deviceId, allowedDeviceIds)
    val containerBg = themeColors?.containerBg
    val context = LocalContext.current
    val openApp = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.let { actionStartActivity(it) }
    val onContainer = colorOrDefault(themeColors?.onContainer, CommonR.color.widgetOnContainer)
    val showEmptyState = allDevices.isEmpty() && maxRows > 0 && metaState != null && clipboardState != null

    val slots = ClipboardWidgetSizing.computeRemoteSlots(allDevices.size, maxRows)
    val visibleDevices = allDevices.take(slots.visibleRemoteCount)
    val overflowCount = allDevices.size - visibleDevices.size
    val displayRows = buildList {
        visibleDevices.forEach { add(ClipboardDisplayRow.Device(it)) }
        if (slots.showOverflow) add(ClipboardDisplayRow.Overflow(overflowCount))
    }

    val compact = androidx.glance.LocalSize.current.width < 80.dp
    GlanceTheme {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .widgetCornerRadius(ClipboardWidgetSizing.OUTER_CONTAINER_CORNER)
                .then(
                    if (containerBg != null) {
                        GlanceModifier.background(ColorProvider(Color(containerBg)))
                    } else {
                        GlanceModifier.background(ColorProvider(CommonR.color.widgetContainerBackground))
                    }
                )
                .then(
                    if (openApp != null) GlanceModifier.clickable(openApp) else GlanceModifier
                )
                .padding(if (compact) 2.dp else ClipboardWidgetSizing.OUTER_PADDING),
        ) {
            if (compact) {
                Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = allDevices.count { it.hasCopyableContent && !it.isStale }.toString(),
                        style = TextStyle(color = onContainer, fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
            } else Column(modifier = GlanceModifier.fillMaxSize()) {
                if (showEmptyState) {
                    val emptyStateRes = if (allowedDeviceIds.isNullOrEmpty()) {
                        CommonR.string.widget_no_sync_devices_label
                    } else {
                        CommonR.string.widget_empty_label
                    }
                    Box(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(ClipboardWidgetSizing.ROW_HEIGHT)
                            .padding(bottom = ClipboardWidgetSizing.ROW_SPACER),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = context.getString(emptyStateRes),
                            style = TextStyle(
                                fontSize = 12.sp,
                                color = onContainer,
                            ),
                            maxLines = 1,
                        )
                    }
                } else {
                    displayRows.forEachIndexed { index, row ->
                        ClipboardDisplayRowContent(
                            row = row,
                            themeColors = themeColors,
                            overflowClick = openApp,
                            bottomSpacing = if (index < displayRows.lastIndex) ClipboardWidgetSizing.ROW_SPACER else ClipboardWidgetSizing.SELF_SECTION_SPACER,
                        )
                    }
                }
                SelfClipboardRow(
                    self = self,
                    themeColors = themeColors,
                )
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
private fun extractSelf(clipboardState: ModuleRepo.State<*>?): SelfClipboardDisplay? {
    if (clipboardState == null) return null
    val baseState = clipboardState as? BaseModuleRepo.State<*> ?: return null
    val selfData = (baseState.self as? ModuleData<ClipboardInfo>) ?: return null
    return SelfClipboardDisplay(
        deviceId = selfData.deviceId.id,
        text = selfData.data.toWidgetPreview().text,
    )
}

@Suppress("UNCHECKED_CAST")
internal fun buildDeviceRows(
    metaState: ModuleRepo.State<*>?,
    clipboardState: ModuleRepo.State<*>?,
    selfDeviceId: String?,
    allowedDeviceIds: Set<String>?,
): List<ClipboardDeviceRow> {
    if (metaState == null || clipboardState == null) return emptyList()

    val metaAll = metaState.all as? Collection<ModuleData<MetaInfo>> ?: return emptyList()
    val clipboardAll = clipboardState.all as? Collection<ModuleData<ClipboardInfo>>
        ?: return emptyList()

    val pairs = clipboardAll
        .asSequence()
        .filter { it.deviceId.id != selfDeviceId }
        .filter { allowedDeviceIds.isNullOrEmpty() || it.deviceId.id in allowedDeviceIds }
        .mapNotNull { clipData ->
            val metaData = metaAll.firstOrNull { it.deviceId == clipData.deviceId }
            metaData?.let { clipData to it }
        }
        .toList()
    val labelsByDevice = disambiguateDeviceLabels(pairs.associate { (_, metaData) ->
        metaData.deviceId to metaData.data.labelOrFallback
    })

    return pairs
        .sortedWith(
            compareBy<Pair<ModuleData<ClipboardInfo>, ModuleData<MetaInfo>>, String>(String.CASE_INSENSITIVE_ORDER) {
                labelsByDevice[it.second.deviceId] ?: it.second.data.labelOrFallback
            }.thenBy { it.second.deviceId.id }
        )
        .map { (clipData, metaData) ->
            val preview = clipData.data.toWidgetPreview()
            val lastActivity = maxOf(metaData.modifiedAt, clipData.modifiedAt)
            ClipboardDeviceRow(
                deviceName = labelsByDevice[metaData.deviceId] ?: metaData.data.labelOrFallback,
                lastSeen = DateUtils.getRelativeTimeSpanString(
                    lastActivity.toEpochMilliseconds(),
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE,
                ),
                clipboardText = preview.text,
                hasCopyableContent = preview.hasCopyableContent,
                deviceType = metaData.data.deviceType,
                deviceId = clipData.deviceId.id,
                isStale = StalenessUtil.isStale(lastActivity),
            )
        }
        .toList()
}

private sealed interface ClipboardDisplayRow {
    data class Device(val device: ClipboardDeviceRow) : ClipboardDisplayRow
    data class Overflow(val hiddenCount: Int) : ClipboardDisplayRow
}

@Composable
private fun ClipboardDisplayRowContent(
    row: ClipboardDisplayRow,
    themeColors: WidgetTheme.Colors?,
    overflowClick: Action?,
    bottomSpacing: Dp,
) {
    Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = bottomSpacing)) {
        when (row) {
            is ClipboardDisplayRow.Device -> ClipboardDeviceRowContent(
                device = row.device,
                themeColors = themeColors,
            )

            is ClipboardDisplayRow.Overflow -> ClipboardOverflowRowContent(
                hiddenCount = row.hiddenCount,
                themeColors = themeColors,
                onClick = overflowClick,
            )
        }
    }
}

@Composable
private fun ClipboardDeviceRowContent(
    device: ClipboardDeviceRow,
    themeColors: WidgetTheme.Colors?,
) {
    val context = LocalContext.current
    val tileBg = colorOrDefault(themeColors?.tileBg, CommonR.color.widgetTileBackground)
    val primaryColor = colorOrDefault(themeColors?.onTile, CommonR.color.widgetOnTile)
    val secondaryColor = colorOrDefault(themeColors?.onTileVariant, CommonR.color.widgetOnTileVariant)

    val rowAction = if (device.hasCopyableContent) {
        actionRunCallback<CopyClipboardCallback>(
            actionParametersOf(CopyClipboardCallback.KEY_DEVICE_ID to device.deviceId),
        )
    } else {
        actionRunCallback<NoOpClickCallback>()
    }

    val titleColor = when {
        device.isStale -> secondaryColor
        device.hasCopyableContent -> primaryColor
        else -> secondaryColor
    }
    val bodyColor = secondaryColor

    val copyLabel = context.getString(R.string.module_clipboard_copy_action)
    val staleLabel = context.getString(CommonR.string.widget_stale_device_content_description)
    // The icon's content description is the row's only accessibility label and the row still
    // copies while stale, so the affordance has to survive alongside the warning.
    val iconDescription = when {
        device.isStale && device.hasCopyableContent -> "$staleLabel. $copyLabel"
        device.isStale -> staleLabel
        device.hasCopyableContent -> copyLabel
        else -> null
    }

    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(ClipboardWidgetSizing.ROW_HEIGHT)
            .widgetCornerRadius(ClipboardWidgetSizing.TILE_CORNER)
            .background(tileBg)
            .clickable(rowAction),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(
                    if (device.isStale) {
                        CommonR.drawable.widget_warning_24
                    } else {
                        device.deviceType.widgetIconRes()
                    },
                ),
                contentDescription = iconDescription,
                modifier = GlanceModifier.size(18.dp),
                colorFilter = ColorFilter.tint(titleColor),
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = device.deviceName,
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = titleColor,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            // This row computes an age but has nowhere to show it, so a stale row leads with it.
            val detailPrefix = if (device.isStale) "${device.lastSeen} \u00b7 " else ""
            if (device.hasCopyableContent) {
                Text(
                    text = detailPrefix + (device.clipboardText ?: ""),
                    style = TextStyle(
                        fontSize = 10.sp,
                        color = bodyColor,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
            } else {
                Text(
                    text = detailPrefix + context.getString(R.string.module_clipboard_widget_no_data),
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontStyle = FontStyle.Italic,
                        color = bodyColor,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
        }
    }
}

@Composable
private fun ClipboardOverflowRowContent(
    hiddenCount: Int,
    themeColors: WidgetTheme.Colors?,
    onClick: Action?,
) {
    val context = LocalContext.current
    val tileBg = colorOrDefault(themeColors?.tileBg, CommonR.color.widgetTileBackground)
    val primaryColor = colorOrDefault(themeColors?.onTile, CommonR.color.widgetOnTile)

    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(ClipboardWidgetSizing.ROW_HEIGHT)
            .widgetCornerRadius(ClipboardWidgetSizing.TILE_CORNER)
            .background(tileBg)
            .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = context.getString(CommonR.string.widget_more_items, hiddenCount),
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = primaryColor,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun SelfClipboardRow(
    self: SelfClipboardDisplay?,
    themeColors: WidgetTheme.Colors?,
) {
    val context = LocalContext.current
    val accentContent = colorOrDefault(themeColors?.onAccent, CommonR.color.widgetOnAccent)
    val accentBg = colorOrDefault(themeColors?.accentBg, CommonR.color.widgetAccentBackground)

    val shareAction = actionStartActivity(ClipboardShareActivity.createIntent(context))

    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(ClipboardWidgetSizing.ROW_HEIGHT)
            .widgetCornerRadius(ClipboardWidgetSizing.TILE_CORNER)
            .background(accentBg)
            .clickable(shareAction),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(R.drawable.widget_clipboard_24),
                contentDescription = context.getString(R.string.module_clipboard_widget_share_action),
                modifier = GlanceModifier.size(18.dp),
                colorFilter = ColorFilter.tint(accentContent),
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = context.getString(R.string.module_clipboard_widget_self_label),
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = accentContent,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = self?.text ?: context.getString(R.string.module_clipboard_widget_self_empty),
                style = TextStyle(
                    fontStyle = if (self?.text == null) FontStyle.Italic else FontStyle.Normal,
                    fontSize = 11.sp,
                    color = accentContent,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
        }
    }
}

private fun colorOrDefault(value: Int?, @ColorRes defaultRes: Int): ColorProvider =
    value?.let { ColorProvider(Color(it)) } ?: ColorProvider(defaultRes)
