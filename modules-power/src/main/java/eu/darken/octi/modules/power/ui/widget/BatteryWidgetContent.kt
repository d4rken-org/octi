package eu.darken.octi.modules.power.ui.widget

import android.text.format.DateUtils
import androidx.annotation.ColorRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import eu.darken.octi.common.debug.logging.Logging.Priority.VERBOSE
import eu.darken.octi.common.debug.logging.log
import eu.darken.octi.common.debug.logging.logTag
import eu.darken.octi.common.navigation.WidgetDeeplink
import eu.darken.octi.common.widget.WidgetTheme
import eu.darken.octi.common.widget.widgetCornerRadius
import eu.darken.octi.module.core.BaseModuleRepo
import eu.darken.octi.module.core.ModuleData
import eu.darken.octi.module.core.ModuleRepo
import eu.darken.octi.modules.meta.core.MetaInfo
import eu.darken.octi.common.R as CommonR
import eu.darken.octi.modules.power.R
import eu.darken.octi.modules.power.core.PowerInfo
import eu.darken.octi.sync.core.StalenessUtil
import eu.darken.octi.sync.core.disambiguateDeviceLabels

internal object BatteryWidgetSizing {
    /** 8dp outer padding × 2 sides + 4dp spacer between bar and percent text + 44dp percent text width. */
    const val BAR_HORIZONTAL_OVERHEAD_DP = 64f

    const val OUTER_PADDING_DP = 8f
    const val ROW_HEIGHT_DP = 30f
    const val ROW_SPACING_DP = 2f

    /**
     * Tile corners use a fixed 12dp radius. Combined with 8dp outer padding and the 16dp
     * container corner, the geometry leaves enough buffer that the first/last rows sit past
     * the container's rounded corner region and don't reveal a visible mismatch. Smaller
     * padding values (≤6dp) pull the row inside the rounded area and expose the mismatch —
     * keep [OUTER_PADDING_DP] ≥ 8dp.
     */
    const val OUTER_CONTAINER_CORNER_DP = 16f
    const val TILE_CORNER_DP = 12f

    /** Glance `Column` truncates beyond ~10 direct children; cap to stay safely under that limit. */
    const val MAX_VISIBLE_ROWS = 10

    /**
     * Number of rows that fit in [heightDp] given outer padding + N rows + (N-1) spacers.
     *
     * For N rows: total = 2 * OUTER_PADDING + N * ROW_HEIGHT + (N - 1) * ROW_SPACING
     *                   = 16 + 32N - 2 = 32N + 14
     * → N ≤ (heightDp - 14) / 32
     */
    fun maxRowsForHeight(heightDp: Float): Int {
        if (heightDp <= 0f || !heightDp.isFinite()) return 1
        val verticalOverheadDp = 2f * OUTER_PADDING_DP - ROW_SPACING_DP
        val perRowDp = ROW_HEIGHT_DP + ROW_SPACING_DP
        val rows = ((heightDp - verticalOverheadDp) / perRowDp).toInt()
        return rows.coerceIn(1, MAX_VISIBLE_ROWS)
    }

    /**
     * Splits the available [maxRows] slots between visible device rows and an optional
     * "+N more" overflow indicator.
     *
     * When [totalDeviceCount] exceeds [maxRows], the last slot becomes the overflow indicator
     * so the user sees that devices are hidden. If only one slot is available, the indicator
     * takes that slot — silent truncation was the reported bug.
     */
    fun computeVisibleSlots(totalDeviceCount: Int, maxRows: Int): VisibleSlots {
        val cappedMaxRows = maxRows.coerceAtMost(MAX_VISIBLE_ROWS)
        return when {
            cappedMaxRows <= 0 || totalDeviceCount <= 0 -> VisibleSlots(0, false)
            totalDeviceCount <= cappedMaxRows -> VisibleSlots(totalDeviceCount, false)
            cappedMaxRows == 1 -> VisibleSlots(0, true)
            else -> VisibleSlots(cappedMaxRows - 1, true)
        }
    }

    data class VisibleSlots(
        val visibleDeviceCount: Int,
        val showOverflow: Boolean,
    )
}

private val TAG = logTag("Module", "Power", "Widget", "Content")

private fun colorOrDefault(value: Int?, @ColorRes defaultRes: Int): ColorProvider =
    value?.let { ColorProvider(Color(it)) } ?: ColorProvider(defaultRes)

internal data class BatteryDeviceRow(
    val deviceId: String,
    val deviceName: String,
    val lastSeen: CharSequence,
    val percent: Int,
    val isCharging: Boolean,
    val isStale: Boolean,
)

@Composable
fun BatteryWidgetContent(
    metaState: ModuleRepo.State<*>?,
    powerState: ModuleRepo.State<*>?,
    themeColors: WidgetTheme.Colors?,
    maxRows: Int,
    allowedDeviceIds: Set<String>? = null,
) {
    val allDevices = buildDeviceRows(metaState, powerState, allowedDeviceIds)
    val containerBg = themeColors?.containerBg
    val context = LocalContext.current
    val openApp = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.let { actionStartActivity(it) }
    val widgetSize = LocalSize.current
    val widthDp = widgetSize.width.value
    val heightDp = widgetSize.height.value
    val barWidthDp = (widthDp - BatteryWidgetSizing.BAR_HORIZONTAL_OVERHEAD_DP).coerceAtLeast(0f)
    val onContainer = colorOrDefault(themeColors?.onContainer, CommonR.color.widgetOnContainer)
    val showEmptyState = allDevices.isEmpty() && maxRows > 0 && metaState != null && powerState != null

    val slots = BatteryWidgetSizing.computeVisibleSlots(allDevices.size, maxRows)
    val visibleDevices = allDevices.take(slots.visibleDeviceCount)
    val overflowCount = allDevices.size - visibleDevices.size
    val showOverflow = slots.showOverflow

    log(TAG, VERBOSE) {
        "layout(size=${widthDp}x${heightDp}dp, maxRows=$maxRows, devices=${allDevices.size}, " +
            "visible=${visibleDevices.size}, overflowCount=$overflowCount, showOverflow=$showOverflow, " +
            "empty=$showEmptyState, allowed=${allowedDeviceIds?.size ?: 0}, " +
            "metaLoaded=${metaState != null}, powerLoaded=${powerState != null})"
    }

    val compact = androidx.glance.LocalSize.current.width < 80.dp
    GlanceTheme {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .widgetCornerRadius(BatteryWidgetSizing.OUTER_CONTAINER_CORNER_DP.dp)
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
                .padding(if (compact) 2.dp else BatteryWidgetSizing.OUTER_PADDING_DP.dp),
        ) {
            if (compact) {
                Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = allDevices.firstOrNull()?.let { if (it.isStale) "—" else "${it.percent}%" } ?: "—",
                        style = TextStyle(color = onContainer, fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
            } else if (showEmptyState) {
                val emptyStateRes = if (allowedDeviceIds.isNullOrEmpty()) {
                    CommonR.string.widget_no_sync_devices_label
                } else {
                    CommonR.string.widget_empty_label
                }
                Box(
                    modifier = GlanceModifier.fillMaxSize(),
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
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    visibleDevices.forEachIndexed { index, device ->
                        val hasFollowingRow = showOverflow || index < visibleDevices.lastIndex
                        BatteryDeviceRowContent(
                            device = device,
                            themeColors = themeColors,
                            barWidthDp = barWidthDp,
                            bottomPaddingDp = if (hasFollowingRow) BatteryWidgetSizing.ROW_SPACING_DP else 0f,
                        )
                    }
                    if (showOverflow) {
                        BatteryOverflowRowContent(
                            overflowCount = overflowCount,
                            themeColors = themeColors,
                            onClick = openApp,
                        )
                    }
                }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
internal fun buildDeviceRows(
    metaState: ModuleRepo.State<*>?,
    powerState: ModuleRepo.State<*>?,
    allowedDeviceIds: Set<String>?,
): List<BatteryDeviceRow> {
    if (metaState == null || powerState == null) return emptyList()

    val metaAll = metaState.all as? Collection<ModuleData<MetaInfo>> ?: return emptyList()
    val powerAll = powerState.all as? Collection<ModuleData<PowerInfo>> ?: return emptyList()
    // Our own row is stamped only when MetaInfo actually changes, so an idle long-running
    // process would otherwise report the user's own device as out of date.
    val selfDeviceId = (powerState as? BaseModuleRepo.State<*>)?.self?.deviceId

    val pairs = powerAll
        .mapNotNull { powerData ->
            val metaData = metaAll.firstOrNull { it.deviceId == powerData.deviceId }
            metaData?.let { powerData to it }
        }
        .let { pairs ->
            if (allowedDeviceIds.isNullOrEmpty()) pairs
            else pairs.filter { (powerData, _) -> powerData.deviceId.id in allowedDeviceIds }
        }
    val labelsByDevice = disambiguateDeviceLabels(pairs.associate { (_, metaData) ->
        metaData.deviceId to metaData.data.labelOrFallback
    })

    return pairs
        .sortedWith(
            compareBy<Pair<ModuleData<PowerInfo>, ModuleData<MetaInfo>>, String>(String.CASE_INSENSITIVE_ORDER) {
                labelsByDevice[it.second.deviceId] ?: it.second.data.labelOrFallback
            }.thenBy { it.second.deviceId.id }
        )
        .map { (powerData, metaData) ->
            val rawPercent = powerData.data.battery.percent
            val safePercent = if (rawPercent.isFinite()) (rawPercent * 100).toInt() else 0
            val lastActivity = maxOf(metaData.modifiedAt, powerData.modifiedAt)
            BatteryDeviceRow(
                deviceId = powerData.deviceId.id,
                deviceName = labelsByDevice[metaData.deviceId] ?: metaData.data.labelOrFallback,
                lastSeen = DateUtils.getRelativeTimeSpanString(
                    lastActivity.toEpochMilliseconds(),
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE,
                ),
                percent = safePercent.coerceIn(0, 100),
                isCharging = powerData.data.isCharging,
                isStale = powerData.deviceId != selfDeviceId && StalenessUtil.isStale(lastActivity),
            )
        }
}

@Composable
private fun BatteryDeviceRowContent(
    device: BatteryDeviceRow,
    themeColors: WidgetTheme.Colors?,
    barWidthDp: Float,
    bottomPaddingDp: Float,
) {
    val context = LocalContext.current
    val accentBg = colorOrDefault(themeColors?.accentBg, CommonR.color.widgetAccentBackground)
    val tileBg = colorOrDefault(themeColors?.tileBg, CommonR.color.widgetTileBackground)
    val accentContent = colorOrDefault(themeColors?.onAccent, CommonR.color.widgetOnAccent)
    val onContainer = colorOrDefault(themeColors?.onContainer, CommonR.color.widgetOnContainer)
    val onTileVariant = colorOrDefault(themeColors?.onTileVariant, CommonR.color.widgetOnTileVariant)
    val onContainerVariant = colorOrDefault(
        themeColors?.onContainerVariant,
        CommonR.color.widgetOnContainerVariant,
    )

    // A stale row drops the accent fill entirely, so its content sits on the plain tile.
    val rowContent = if (device.isStale) onTileVariant else accentContent
    val percentColor = if (device.isStale) onContainerVariant else onContainer

    val rowClick = WidgetDeeplink.buildIntent(context, device.deviceId, WidgetDeeplink.ModuleType.POWER)
        ?.let { actionStartActivity(it) }

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(bottom = bottomPaddingDp.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .height(BatteryWidgetSizing.ROW_HEIGHT_DP.dp)
                .widgetCornerRadius(BatteryWidgetSizing.TILE_CORNER_DP.dp)
                .background(tileBg)
                .then(
                    if (rowClick != null) GlanceModifier.clickable(rowClick) else GlanceModifier
                ),
        ) {
            val fillWidth = if (device.isStale) 0f else (barWidthDp * device.percent / 100f).coerceAtLeast(0f)
            if (fillWidth > 0f) {
                Box(
                    modifier = GlanceModifier
                        .width(fillWidth.dp)
                        .height(BatteryWidgetSizing.ROW_HEIGHT_DP.dp)
                        .widgetCornerRadius(BatteryWidgetSizing.TILE_CORNER_DP.dp)
                        .background(accentBg),
                ) {}
            }
            Row(
                modifier = GlanceModifier.fillMaxSize().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(
                        when {
                            device.isStale -> CommonR.drawable.widget_warning_24
                            device.isCharging -> R.drawable.widget_battery_charging_full_24
                            else -> R.drawable.widget_battery_full_24
                        },
                    ),
                    contentDescription = if (device.isStale) {
                        context.getString(CommonR.string.widget_stale_device_content_description)
                    } else {
                        null
                    },
                    modifier = GlanceModifier.size(20.dp),
                    colorFilter = ColorFilter.tint(rowContent),
                )
                Spacer(modifier = GlanceModifier.width(4.dp))
                Text(
                    text = device.deviceName,
                    style = TextStyle(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = rowContent,
                    ),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.width(4.dp))
                Text(
                    text = "\u00b7 ${device.lastSeen}",
                    style = TextStyle(
                        fontWeight = if (device.isStale) FontWeight.Bold else null,
                        fontSize = 11.sp,
                        color = rowContent,
                    ),
                    maxLines = 1,
                )
            }
        }
        Spacer(modifier = GlanceModifier.width(4.dp))
        Text(
            text = "${device.percent}%",
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = percentColor,
            ),
            modifier = GlanceModifier.width(44.dp),
        )
    }
}

@Composable
private fun BatteryOverflowRowContent(
    overflowCount: Int,
    themeColors: WidgetTheme.Colors?,
    onClick: Action?,
) {
    val context = LocalContext.current
    val tileBg = colorOrDefault(themeColors?.tileBg, CommonR.color.widgetTileBackground)
    val titleColor = colorOrDefault(themeColors?.onTile, CommonR.color.widgetOnTile)

    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(BatteryWidgetSizing.ROW_HEIGHT_DP.dp)
            .widgetCornerRadius(BatteryWidgetSizing.TILE_CORNER_DP.dp)
            .background(tileBg)
            .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = context.getString(CommonR.string.widget_more_items, overflowCount),
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = titleColor,
            ),
            maxLines = 1,
        )
    }
}
