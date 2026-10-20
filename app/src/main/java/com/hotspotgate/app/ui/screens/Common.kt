package com.hotspotgate.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.formatDateTime
import com.hotspotgate.app.core.formatDurationCompact
import com.hotspotgate.app.core.formatRate
import com.hotspotgate.app.core.formatRelative
import com.hotspotgate.app.data.ClientDevice
import com.hotspotgate.app.data.db.DeviceKind
import com.hotspotgate.app.hotspot.ChartRange
import com.hotspotgate.app.ui.components.DeviceAvatar
import com.hotspotgate.app.ui.components.HgDivider
import com.hotspotgate.app.ui.components.RollingNumber
import com.hotspotgate.app.ui.components.pressHighlight
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 页面顶部：一行小字（可选）+ 大标题 + 右侧动作。 */
@Composable
fun PageHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = HgTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 0.dp, top = 6.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (eyebrow != null) Text(eyebrow, style = HgTheme.type.calloutStrong, color = c.text3)
            Text(title, style = HgTheme.type.h1, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = HgTheme.type.callout, color = c.text3)
        }
        trailing?.invoke(this)
    }
}

/**
 * 一台在线设备。右侧是它此刻的网速；不在传数据就淡淡地写「空闲」，
 * 让真正在跑流量的那几台在列表里一眼跳出来。
 */
@Composable
fun DeviceRow(
    client: ClientDevice,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    divider: Boolean = false,
) {
    val c = HgTheme.colors
    Column(modifier.fillMaxWidth()) {
        if (divider) HgDivider(inset = 74.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressHighlight(onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DeviceAvatar(client.kind, size = 42.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = client.name ?: "未知设备",
                    style = HgTheme.type.bodyStrong,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = deviceSubtitle(client),
                    style = HgTheme.type.caption,
                    color = c.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RateBlock(client)
        }
    }
}

@Composable
private fun RateBlock(client: ClientDevice) {
    val c = HgTheme.colors
    when {
        !client.trafficAvailable -> Text(client.ip, style = HgTheme.type.caption, color = c.text4)
        client.totalRate < IDLE_RATE -> Text("空闲", style = HgTheme.type.caption, color = c.text4)
        else -> Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(LucideIcons.ArrowDown, contentDescription = "下行", tint = c.accent, modifier = Modifier.size(12.dp))
                RollingNumber(
                    text = formatRate(client.rxRate),
                    value = client.rxRate.toDouble(),
                    style = HgTheme.type.captionStrong.copy(fontFeatureSettings = "tnum"),
                    color = c.accent,
                )
            }
            Text("↑ ${formatRate(client.txRate)}", style = HgTheme.type.micro, color = c.text3)
        }
    }
}

/** 低于这个速率算空闲：后台心跳、推送这些零碎流量不值得标成「在传数据」。 */
private const val IDLE_RATE = 2 * 1024L

private fun deviceSubtitle(client: ClientDevice): String = buildString {
    append(kindLabel(client.kind, client.modelIdentifier))
    append(" · 已连 ")
    append(formatDurationCompact(client.connectedMillis))
}

/** 「Mac」或者带上机型标识「MacBookAir10,1」里更好读的那部分。 */
fun kindLabel(kind: DeviceKind, model: String?): String = kind.displayName

/** 趋势图横轴的刻度。 */
fun chartAxisLabel(range: ChartRange, timestamp: Long): String {
    val pattern = when (range) {
        ChartRange.HOUR, ChartRange.SIX_HOURS, ChartRange.DAY -> "HH:mm"
        ChartRange.WEEK, ChartRange.MONTH -> "M/d"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))
}

/** 按住图表时气泡里的时间：一个桶的起止。 */
fun chartTooltipTitle(range: ChartRange, timestamp: Long): String {
    val end = timestamp + range.bucketMs
    val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
    return when (range) {
        ChartRange.HOUR, ChartRange.SIX_HOURS, ChartRange.DAY ->
            "${clock.format(Date(timestamp))}–${clock.format(Date(end))}"
        ChartRange.WEEK, ChartRange.MONTH -> formatDateTime(timestamp)
    }
}

/** 离线设备的副标题：上次什么时候在。 */
fun lastSeenLabel(timestamp: Long): String = "${formatRelative(timestamp)}在线"
